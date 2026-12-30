# Technical decisions

## 2026-12-30: The widgets follow the new calendar

- Found in a review of all nine widgets (Wim).
- Maand and Nu's "Volgende" show planned routines as routines, as the app's Maand does. Before, the routine's calendar event showed there
  as an ordinary appointment. Both get the Categorieën choice.
- Maand shows titles where two or more fit under a day's number, as many as fit, and ends with "+N". Before, at most three, and what
  didn't fit was left out without a sign.
- Nu and Tijd show a running Toggl timer, with its stop. They said "Geen timer actief" while one ran. A Toggl timer still has no notification.
- A bar of the week in Tijd opens Tijd: the calendar it opened no longer shows tracked time.
- Glance draws nothing when a widget has more than about 500 parts, which happened to a full Maand at its largest size. A day's titles
  are one layout of their own now (`MonthTitles`, `widget_month_day.xml`), at most six lines.
- A short item in Dag is as high as its title where nothing follows at once, so 15 minutes has a name too.
- Emulator run `gallery` pictures every widget in many sizes without a launcher (`WidgetGalleryActivity`, debug builds only). It showed
  that removing any widget crashed Planner in the background.
- The app makes a widget's picture on one thread at a time. After a change it did so on several, where Glance can copy the picture while it
  is still being filled: 6 of about 530 pictures on the emulator were empty. That empty widget stayed on the home screen until the next
  change, which may be part of "the Planning widget keeps disappearing" next to its weight (see "A widget's list stops before it gets too heavy").

## 2026-12-30: The watch after the new calendar

- **A whole day is a 32dp line on the watch.** Wim found all-day events too tall. They were meant to be 48dp since 2026-12-29, but Wear's
  card keeps its own least height of 64dp whatever least height it is given, so nothing had changed on screen. A button with a set height
  does it, as Material's compact button is 32dp. That is under the 48dp advised for a touch target; the line is as wide as the screen, and a
  taller one was exactly the complaint. Whole-day tasks and routines follow, so a day's lines are alike.
- **The next appointment names its day.** The tile and complication showed "08:30" in the evening for tomorrow's appointment.
- **The watch drops what has passed by itself.** The phone does so when it sends, but out of its reach yesterday stayed on the watch.

## 2026-12-30: Planned tasks and routines are filled like appointments

- Since the hours became soft blocks, the outline of tasks and routines was the hardest line on the screen, and Wim found it harsh.
  In Material 3 an outlined card has the most emphasis and a filled one the least, so a task looked louder than an appointment.
- Wim chose from four looks: the same fill as an appointment, with the icon as the only difference. A half-strength fill nearly vanished on
  the tinted background above the hours, a thinner line stayed a line, and a neutral grey block lost the project's colour.
- This replaces "outlined in every phone view" (2026-12-18), the dashed line on the PC and the website, and the rule that a task drops
  its tick where the title needs the room (2026-12-29): with one fill for all, the icon has to be there. It takes about two letters of
  a title in Week and Maand on a phone.
- The Day and Month widgets show the icons too, and the Day widget gives a routine its own colour instead of grey.

## 2026-12-30: Events load ahead of the scrolling, and wait for nothing else

- Items took about three seconds to appear while scrolling the phone's calendar (Wim). Every new month started a whole refresh, and its events
  showed only when Notion, ClickUp and Toggl had answered too. Now the events of the shown weeks are asked for on their own,
  beside any refresh, and the tasks (which don't depend on the weeks shown) are left alone.
- The events of three months before and after what is shown load in the background, on every platform, filled up again when less than a
  month and a half is left. Up to 400 days of events stay (was 120); tracked time keeps its 120 days, as asking Notion for more is slow and the calendar doesn't show it.
- Loaded weeks show at once. On the phone they are read again when they were last read over five minutes ago, or when a change elsewhere was
  announced; the PC and the website read the shown weeks again every minute, as before.
- The offline copy holds these months too, on the device only.

## 2026-12-30: List widgets show all-day events in two columns, without folding

- Three rules for folding by height followed each other in two days (as far as something comes into view, until the first appointment, a third of the
  list), and each looked wrong somewhere: on days further down one scrolls anyway, so "+1" there hid something for nothing (Wim). Two beside each other,
  as in Dag, save half the lines without hiding any. The price is titles cut short in a narrow widget; Wim chose it over a plain list.
- This replaces what the entries below say about the Planning and Agenda en taken widgets. The Month widget doesn't scroll and still folds.

## 2026-12-30: All-day events take at most a third of a list widget

- Folding only until the first appointment showed (3.32.1, below) left three all-day lines and one of four appointments in a small Planning
  widget. A share of the height keeps most of it for appointments, tasks and routines at every size, and grows with
  the widget, so a taller one still never folds more. It holds per day, so tomorrow's all-day events don't fill the rest either.

## 2026-12-30: Folding all-day events only where there is no room

- Planning and Agenda en taken folded whenever that brought one more line into view. At some heights that was one appointment
  at the very bottom, so a tall widget showed "+1" while a lower one showed every all-day event. Now they stop folding once the first
  appointment, task or routine shows: the rest is a scroll away, and more room never means more folding.
- The estimated line height follows what a phone really draws (1.45 times the text size, was 1.2), so that first appointment isn't cut off.
- In Maand and the all-day row (every platform) a full day counts for itself. It went on all its days before, so one full Sunday put
  "+1 more" on the whole week, with room under it. Cutting the bar around the full day was tried and dropped the same day: a long
  event that is gone on one of its days looks wrong (Wim). So the full day's own items go into "+N", and a bar is cut only where
  the bars alone are too many.
- Bars over several days go above the one-day items there, an exception to the order of the calendars (Wim). That order alone put a
  birthday above a week-long event, with an empty line on the other six days. It still holds within the bars and within the rest.

## 2026-12-29: What isn't loaded is never shown as empty or counted

Found in the second audit round of the evening.

- **This week's tracked time always comes along** with a load on the phone (`LoadedSpan.withNow`), whatever weeks the calendar shows: Tijd, the
  widgets and the watch count it. Before, a refresh far away in Planning left them without it.
- **Days that no calendar has answered for are remembered** on the PC and the website (`eventsKnown`): the message on top says that they could not be
  loaded, and they are asked for again when shown. Tasks planned there still show, as the app has those itself.
- **A routine planned for a whole day has no time**, so it is missed only when that day is over. A reminder still comes at the routine's own time.
- **The assistant's connector leaves alone what Health Connect ticked off**, as the apps do; one more of a counted routine can be added.

## 2026-12-29: Items for several days move by the day they are held at

Found in the audit after long events became bars above the hours. An all-day event already kept the day it was picked up on; a task did not.

- **Tasks do the same now**, on every platform: held at their second day, they start one day before the day they are dropped on. An overdue
  task shows on today and not on its own days, so it goes to the day it is dropped on.
- **A task of a day or longer can't be dropped on the hours**, as such an event can't.
- **A long press let go without moving changes nothing** on the phone, also for items without a menu.
- **The stretch the time entries are loaded for is kept apart** (`entriesFrom`, `entriesTo`): Planning's further weeks bring events only,
  and a week's total must never be too low.

## 2026-12-29: The hours without lines, the date beside the all-day items

Wim finds Google Calendar's day view cleaner than ours and asked for the same idea in Dag, 3 dagen, Week and Maand; the mockup was agreed
the same evening, with "Keep desktop Fluent".

- **Android** draws each hour of a day as a soft block on the tinted background, in place of a panel with lines. Dates and all-day items lie
  straight on that background. Maand's tiles get the same gaps and corners; today's tile is no longer tinted, as its circle says it.
- **PC and website stay Fluent 2**, so no blocks: one surface with softer lines between hours and days, and a single line above the hours.
  Today's column lost its tint for the same reason.
- **Dag has its date in the hour column** on a phone, the PC and the website, beside the all-day items, so its own header row is gone. That row
  is there without all-day items too: its free room makes a whole-day item and takes a dropped task.
- The week row stays in Dag (Wim), so the date is on screen twice there. How all-day items fold is unchanged (Wim).
- A tablet has the hour blocks but keeps its dates on one line above the columns, in Dag too.

## 2026-12-29: Beschikbaar without a sign, and the desktop after the phone's round

Wim had the phone's changes of 27 to 29 December checked against the PC and website, and agreed to these.

- **An event shown as free looks like any other**, on every platform. This replaces the dashed border of 2026-12-09: a dashed
  outline now means a planned task or routine, and whether an event leaves the time free matters to others more than in your own calendar.
  Its details still say it.
- **Planning's title is the month** of the day on top, as on the phone. A range suggested an end that the list doesn't have.
- **Offline is told once**, by the button on top. Before, a red line per list said the same. A list with nothing in it still says why.
- **The refresh button turns into a spinner** while it loads, on every tab. The calendar's own spinner stays away meanwhile.
- **Status menus are ordinary drop-downs with a colored dot** on the PC and website, not the phone's round pills: the desktop stays Fluent.
- **Planning's color strip is solid** for planned items too, as in the hours, and **P** opens Planning.

## 2026-12-29: A calmer calendar: today, the past, long events and weekends

Wim's asks of one evening, on every platform.

- **Today is a filled circle, the chosen day a soft one**, everywhere a date is marked, as Google Calendar does. Before, the phone's
  week row had it the other way round (chosen filled, today a ring) and Week and 3 dagen only colored the number. Material's date picker on
  Android draws today as a ring while another day is chosen, and has no setting for it; rebuilding the picker for that wasn't worth it.
- **Nothing gets lighter because it is over.** This ends the fading of issue #229 and the rules about when an open task fades. A missed
  routine no longer fades either (it did since 2026-12-20); done and skipped ones still do, since that says something else than "past".
- **An event of 24 hours or longer is one bar above the hours** in Dag, 3 dagen and Week. It filled every column of the hour grid.
  Only the drawing changed: it stays an event with times, and dragging the bar moves whole days.
  Time slots stay in the hours, because their tasks are drawn inside them.
- **The free room beside a date makes a whole-day item**; a tap on the chosen day in the week row no longer does.
- **Weekend days have no shade of their own** in Maand on the phone (the only place that had one). Days of another month keep theirs.

## 2026-12-29: A finger pulls a block's edge only after holding it

On the website by touch, a swipe that began on the bottom edge of a block made it longer or shorter instead of scrolling. The edge now waits
for the same 350 ms hold as moving a block (`pullEdge`); a mouse still pulls at once.

## 2026-12-29: A routine's streak follows the schedule it had then

A streak and percentage judged the past by today's schedule: a pause that ended, or a time that was added, made earlier days read as
missed. Wim said yes to storing what is needed for it. The earlier schedules are kept in the person's own Notion, in a text column of the
routines database (Eerdere schema's), made at the first change, as Duur and the supply columns were. Not in the synced settings: the
routines live in Notion, and there every device and the MCP server read them with the routine itself. One line per schedule, readable in Notion.
The first change of a day counts, so trying out times leaves nothing behind. When the column can't be made, the change itself still
goes through. An older version of the app leaves the column alone. What was paused or changed before this version isn't known: a routine that is paused
now is taken to have run up to its last entry.

## 2026-12-29: A widget keeps its picture whatever the connection does

Wim saw a widget disappear on a bad connection (issue 519). Reading the code found four ways: the Routines widget waited for Notion before it
drew and ran out of time; when a drawing failed, Glance replaced the widget by its error layout; the widgets were drawn after the
reminders were sent to the watch, through Google Play services, without a time limit; and only two of the four widgets with a list were drawn again at
unlock, where some Android versions drop the list. All four are closed. It could not be reproduced on a phone here.

## 2026-12-29: Google's deadline can be the planning, and a used date swaps

Wim couldn't choose Deadline as the planning of a Google Tasks source (issue 510): it wasn't in the list, and it would have been
grey, because the deadline used it already. It is in the list now, and picking a date the other drop-down uses swaps the two,
for every source on every platform. Google takes its own deadline only through Google Tasks (advanced); without that connection such a
planning shows in the calendar but can't be moved in Planner. The stored settings keep their format: `planFrom` can now also hold `deadline`.
An older version of the app reads that as Google's date.

## 2026-12-29: The phone's calendar after a day of use

Wim used v3.29 and asked for these changes (issues 506 to 518). They change parts of the entry of 2026-12-28 about the floating toolbar.

- **No Vandaag button on the phone.** The chosen view tapped again, or Kalender in the bottom bar, goes to today. The PC, the website and a tablet keep
  their button; they have the room.
- **The refresh button replaces pulling the screen down**, on every tab. It also carries what the red banner and the offline icon showed:
  a cloud, red when something failed, with the details in a dialog. One place for everything about being up to date.
- **The toolbar and "+" ride on the Taken sheet and fade together**, and the sheet can be pulled up from the bottom bar.
- **A date title above every column** in Dag, 3 dagen and Week, and the week row in all three, always from the first day of the week in Settings.
- **Compact items in Maand** came back on the phone, as icons, only in days with room left (2026-12-28 left them out).
- **The timer's badge** is a dot without the time.
- **Dark theme:** the calendar panel is lighter than what is around it, as in light.
- **A task dragged from a list** lands above the finger. Items moved within the calendar keep the spot where they were picked up, or they would jump at the start.

## 2026-12-29: Repairs of the audit of 2026-12-29

- **An expired Google sign-in keeps its reminders** on the phone and the watch, as it keeps what it shows (2026-12-23). Until then the
  background refresh took every alarm away without a word.
- **A large account's offline copy** on the PC and the website holds the weeks around today (two back, six ahead) when all of it
  doesn't fit in the browser's storage (about 5 million characters). Until then nothing was kept. The phone keeps a file and isn't limited.
- **Place suggestions** are limited to 2000 a day per account, beside 100 a minute, counted in memory. The quota in Google Cloud stays
  the only limit over all accounts together (`docs/sign-in-setup.md`).
- **Left for Wim, it changes stored data:** a routine's streak and percentage judge the past by today's schedule. Done later that day, see
  "A routine's streak follows the schedule it had then".

## 2026-12-28: The phone's views in a floating toolbar, a week row on top, the timer on Tijd

Wim asked for Material 3's floating toolbar for the views, with "+" beside it, and approved the fourth mockup. It was rejected on
2026-12-14 for taking too much room together with the Taken sheet; it fits now, because the folded sheet became 24dp, the
timer bar left the calendar and the toolbar and "+" leave while scrolling.

- **Phone only.** The PC and the website have the room: views on top, day headers, the timer bar, and compact items in Maand
  stay (Wim). A tablet keeps its layout too. Only the project cards changed there as well.
- **Project chips and cards** get a grip, and a tap filters the list under them for as long as it is open. Project time is made by
  dragging one or with "+", no longer by a click on the card.
- **The hours end at midnight again.** The tinted hours after it (2026-12-27) existed only to scroll clear of "+".
- **The timer** shows on Tijd, with the running time as a badge in the bottom bar. Stopping it from the calendar takes two taps
  instead of one; Wim chose this.
- **The week row** holds only weekdays and dates; dots and compact items in it were tried and dropped (Wim).
- Events lost their border on Android, so a border means planned. The toolbar is the one in the Material library already used; no new dependency.

## 2026-12-28: Back to the views with tabs

The one calendar view (v3.26.0) and its simpler version with a month and hours (v3.27.0) did not work for Wim in use. He asked for
the calendar as it was before, with the tabs Planning, Maand, Week, 3 dagen and Dag on top, and everything else made since
kept. Both were undone in the code (PR 494 and PR 497), on every platform. What stays:

- The repairs of the audits, also those in the calendar that the old views needed too: the list no longer loads on by itself for years
  when nothing is planned, it is one stop for the Tab key, drops after a pinch land on the right hour, and an
  open calendar goes along to the new day after midnight.
- The layout of a tablet for a phone on its side, and the vibrations on the phone (`docs/design.md`).
- The synced settings never changed format, so nothing has to be converted.

## 2026-12-28: The time zone only when it matters, Open-Meteo in the weather's own line

Wim found an opened appointment too full. An appointment opens as a form at once, without a separate reading mode, so
"only when it differs, always while editing" became: the time zone shows when its clock differs from the device's, and
always from the first date or time field opened or the first change. Paris on a phone in Brussels counts as the same: the
clock is what matters, not the name.

The line "Weer voor Gent · Open-Meteo" under the card is gone. The name stays, in the weather's line, because the licence
(CC BY 4.0) asks for it; the place is left to hover and screen readers. As that line was the phone's way to Open-Meteo's
website, a tap on the weather now goes there without Expressive Weather (revises 2026-12-27, when it was only text then).

## 2026-12-28: Maand on the PC and the website scrolls up and down too

Until now they showed one month at a time, because nothing covers the last week there (2026-12-24). Wim asked for the
phone's scrolling here as well: weeks around the turn of a month are seen together, and both apps work alike.
The rules are the phone's: five weeks on screen, the title follows the month in the middle, the current week on the
second row when Maand opens and after Vandaag. What differs:

- The arrows (and J / K) stay and go a month at a time. There is no scrollbar: on two hundred years of weeks it says nothing.
- A month of six weeks no longer fits at once; its last week is one scroll away, as on the phone.
- Only the weeks on and near the screen are drawn, and scrolling through months loads once it slows down.
- In a phone-width window the top bar stays in Maand: the weeks share the height, so they would grow while scrolling.

## 2026-12-27: Routines under their next date in the calendar's list

Every routine not due today stood under Later, also one due tomorrow. Wim chose to keep them all in the list, under
their next date as tasks are (over showing them only on the day itself), so planning ahead by dragging stays
possible. A missed routine still isn't carried over (2026-12-13).

- A planned routine shows its next planned moment as a label, as a task; one not due today has no tick circle.
- The phone's sheet also followed the Routines tab's filter, unlike the PC. Now only the sheet's own filter applies.

## 2026-12-27: Expressive Weather opens at the place too

Wim's briefing for a link `expressiveweather://open?lat=&lon=&name=&day=`, proposed to that app (its pull request 24,
not merged yet). Planner tries it first and falls back to the day only (its notifications' way, 2026-12-26), then
the website, so it works with today's version and gets the place after an update. This replaces "a place can't be
passed" of 2026-12-26.

- The server's answer now has the `lat` and `lon` it asked Open-Meteo with (two decimals): both apps show the same
  place, and Planner never guesses one from a name. An older server or different places: no place in the link.
- If the link changes before that app takes it, `Weather.appLink` is the only thing to change; until then the
  fallback works.

## 2026-12-27: The weather itself opens Expressive Weather

Wim asked to tap the weather, not only the line under it, and only with the app installed. Knowing that
needs a `<queries>` entry for `dev.vis.weather` in the manifest: it lets Planner see that one app, is not a
permission and asks nothing. Each moment opens at its own day.

## 2026-12-26: The phone's weather link opens Expressive Weather

Wim asked for his own weather app instead of Open-Meteo's website under the weather. The app has no
public link, so Planner starts its main screen with the day as its own notifications do
(`dev.vis.weather.OPEN` = `day:N`, read from its source at bb1fba6): should that change, it still just
opens. A place can't be passed: it only knows the places saved in it. Without the app the website opens as
before; no permission is needed. The PC and website keep the website.

## 2026-12-26: The last known security warnings in the build tools fixed

axios 1.23 (inside `wait-on`, development only), and `overrides` in `windows/package.json` for `tar` 8 and `minimatch` 11:
electron-builder 26 still asks for older versions with known holes, and its version 27 is not final. Only
the affected `minimatch` versions are replaced; the older ones other tools use are a different kind and
not affected. The overrides can go once electron-builder asks for fixed versions itself. This replaces
the open point of 2026-12-22.

## 2026-12-26: No screen of its own for a planned routine

Released in 3.21.0 and taken back the same day: Wim didn't like it. A planned routine opens the routine again, with all
its moments. What it was for, seeing which weather belongs to which moment, is solved in the list itself: the weather
is with its day (spec, "Weather").

## 2026-12-26: Weather in opened items, from Open-Meteo

Wim asked whether planned items should show the weather. It shows only in an opened event, project time or routine, not in
the calendar, which is full enough (spec, "Weather"). He approved the new host `api.open-meteo.com`, sending an opened
item's location to Google Maps to find it, and two synced settings (`home`, and `weather` per routine category).
- **Through the worker** (`POST /places/weather`), as the place suggestions: the Maps key stays there, Open-Meteo
  never sees the phone or PC, only coordinates rounded to two decimals, and the rules are in one place for all apps.
- **Google finds the place, not Open-Meteo:** Open-Meteo looks up place names and postal codes, and calendar locations are
  often full addresses. Text Search asked only for the id, then Place Details with Essentials fields (`location`,
  `types`, `addressComponents`), so no dearer field is asked for.
- **Home is kept as text,** not as coordinates: Google's terms limit keeping those.
- **Open-Meteo's free service** is for non-commercial use; Planner is for private use only (Wim, 2026-12-26). If that
  changes, it needs a paid plan. Its data is CC BY 4.0: its name with a link is on the line.
- Events of the phone's own calendars have no weather: `PRIVACY.md` promises that they stay on the phone.
- No new dependency and no location permission.

## 2026-12-23: +1 is for the planned moment, and the calendar shows only planned ticks

"+1" on a routine counted per week or month left its planned moment of that day open, which then turned red. It now
ticks that moment (`countedMoment`, all apps and the assistant). A later +1 gets a page of its own without a time, so
dragging the planned one takes nothing along. Health Connect's own counts don't use the planned moment yet (issue 441).

Changing a routine's time put every old tick in the calendar, because its time was no longer one of the routine's. A
done or skipped moment now shows only when it was planned (it has a Google event), is Always planned, or is a counted
routine's own planned moment. A few moments planned at another time before planning became Google events (2026-12-14)
no longer show as a block; they are still in the routine's history.

## 2026-12-23: A Toggl change made here beats a list asked before it

Toggl's list can take seconds, and one asked just before a start, stop or delete undid that on the screen.
`createTogglEdits` (`lib/toggl.js`) lays such changes over lists that were asked earlier, for ten minutes; a list asked
later always wins. Android already merged this way.

## 2026-12-23: A hidden guest list is still an invitation

An organizer can hide who is invited; Google then names only you. Such an event counted as an event of your own without
guests, so it could be dragged and become project time. Anything organized by somebody else that has you as attendee
now counts as a meeting (`hasGuests`, Android `CalEvent.withOthers`, the assistant).

## 2026-12-23: A new Toggl entry without an answer is looked up

Toggl isn't in the offline queue. When a start gets no answer, Planner reads Toggl's list and takes the entry with the
same text, project and start (`isMadeFrom`), instead of saying it failed and counting the time twice on a second try.

## 2026-12-23: One workout logged by two apps counts once

A watch and Strava each write the same run to Health Connect, and a routine counted both. Sessions that share at least
three quarters of the longer one's time are now one (`HealthLinks.once`); all their ids are kept with the tick, so the
other record isn't counted later. A tick by hand and the workout itself still count apart (spec section on routines).

## 2026-12-23: A change of a deleted event is an error

Google answers a change of an event that was deleted elsewhere as if it went well. The PC, the phone and the assistant
now look at the status in that answer and say the event no longer exists. Bringing one back (undo, a routine's series)
sends the status itself, so it still works.

## 2026-12-23: Google's descriptions are shown as text

Google Calendar keeps what is typed there as HTML, and Planner showed the tags. The form, an invitation and the
comparison now show readable text ("text (address)" for a link; `lib/readableText.js`, Android `ReadableText`). The
event keeps its own description until someone changes this text; then it is written as plain lines, so bold and lists go.
Undo puts the original back.

## 2026-12-23: The coming 15 days are always loaded on the PC

Reminders are worked out from the loaded events, so looking at another month meant no reminders. `loadEvents` now loads
the coming days beside what is shown (`withSoon`), as the phone's background load does. They don't count as loaded
weeks (`loadedRange`): the calendar still loads them when they are opened.

## 2026-12-23: A timer that makes way ends when the new one starts

"Timer wisselen?" for a timer that starts earlier let both run over the same minutes. The old one now ends at that start,
never before its own (`handoverEnd`, on the PC and the phone, Notion and Toggl). Stop remembers when it was pressed while
its form asks for something.

## 2026-12-23: A waiting change belongs to an event in a calendar

A meeting two Google accounts of one person are invited to has the same id in both calendars. The offline queue only
looked at the id, so a change or delete of one copy was joined with the waiting change of the other. It now looks at the
calendar too, and follows a move to another calendar (`writesTo`, on the PC and the phone).

## 2026-12-23: A Notion task can be changed on the phone while its page can't be read

Offline the task's form only showed an error. The title, the status and the planning are now filled in from the loaded
task and saved through the offline queue; the deadline is shown and the other properties come once the page can be read.

## 2026-12-23: A whole day's reminder comes late only when the device was off

A reminder about a whole day (a task planned for today, a deadline today, a birthday) never came when the device was off
at its time. It now comes once the device is back, within a few minutes of its start, and only when the device was
really off at that moment: the PC knows by the last time it planned its reminders (`planner.notifyRun`), the phone by
its last restart. It waits for the first load, so a task ticked off elsewhere stays quiet. A task planned for today in the afternoon still doesn't remind at once.

## 2026-12-23: A series of a routine that no longer wants it is taken out at a later load

The "Altijd inplannen" series of a routine that was changed, paused or deleted stayed when Google refused the delete or
Planner closed before it. Each load now looks for such series and deletes them, after reading the settings and the
routine again. Only series Planner made itself, under a Google account signed in here, that nobody changed for ten
minutes, and only for another time, a pause or "Altijd inplannen" off: never because of the calendar it is in (the user
can have moved it there), nor when a column of the routines database is missing. Deleting a project or a routine source leaves its series: the routine itself still exists in Notion.

## 2026-12-23: An expired sign-in keeps what it showed

Tasks and hours of an account whose sign-in ran out stay, with "sign in again" above them. Only a disconnected account
takes its tasks along.

## 2026-12-23: A form writes only what was changed in it, beside what Notion holds

The form that asks for missing fields at Stop wrote every field back as it was when the form opened, over a text changed on
another device meanwhile. It now hands over only what was typed. A Notion field can also hold more than Planner shows
(a second relation or person, a mention or a link in a text): `keepRest` / `KeepRest` puts the changed part in place and
leaves the rest. Undo writes the whole field back. A file stored in Notion itself has an address that expires, so it is never written back.

## 2026-12-23: One write at a time per task

Two quick moves of the same task could reach Notion or Google in the wrong order, and a refusal put back a day that was
never stored. Moves of one task now wait for each other, on the PC and the phone, and a refusal goes back to the last
day the service has. A slot takes a task only when the task's own service accepted the time.

## 2026-12-23: A reminder goes when its event or timer is gone

On the phone a reminder of an event that was moved, declined or deleted elsewhere, or of a timer that was stopped, stayed until it was
swiped away. It now goes at the next refresh. While the day of the event isn't loaded, or the event was made offline, it stays.

## 2026-12-23: Somebody else's running timer isn't yours

In a Notion time database shared with colleagues, their running timers showed as your own, and starting a timer
stopped theirs. When the project's time tracking has a person field with a default (you), a running entry that
names only other people is now left alone, on the PC, the phone and by the assistant. Their stopped entries stay in the
lists. The timer a device started itself always stays on that device, whoever is filled in later. Without such a field Planner can't tell whose timer it is: Notion says which connection made a page, and that
is not reliably a person.

## 2026-12-23: A project keeps its time tracking while its timer runs

Deleting the project, switching its time tracking off or choosing another database left a timer that nothing could stop
any more. Planner now asks to stop the timer first, also when an imported settings file would do it. Another Toggl
workspace or account counts too. It asks nothing when the account isn't connected: the timer couldn't be stopped then either.

## 2026-12-23: An event remembers every try that made it

The offline queue kept only the first try of a new event. When a later try was the one that arrived, a change back to
the first text was taken for "already there". Every try that said something else is kept, and the one the
event contradicts least counts as the one that made it (`madeBy`).

## 2026-12-23: Place suggestions have a limit per account

Every suggestion costs money on the server's Google Maps key and any signed-in account could ask without end. An account now
gets 100 a minute, counted in the memory of its own Durable Object: nothing is stored. A daily ceiling is set in Google Cloud.

## 2026-12-23: Change messages stop when their account goes

The phone takes its webhooks at ClickUp and Toggl away before it disconnects that account or deletes the server's data;
afterwards the sign-in needed for it is gone. Signing out leaves them: another phone may use them.

## 2026-12-23: One timer at a time, Notion and Toggl together

Starting a Toggl timer while a Notion timer ran (or the other way around, or in another Toggl account) let both run, and
the same hour counted twice. "Timer wisselen?" now stops the other one first, in both apps, as the assistant's
`start_timer` already did. The widget starts nothing while either runs; the watch and a reminder's button send you to the
phone for a Toggl timer. Toggl has no offline queue, so a Toggl timer that can't be stopped now doesn't block the
new one: it starts and Planner says that the other still runs. One that was stopped or deleted elsewhere counts as stopped.

## 2026-12-23: One database that fails doesn't take the others along

Routines and their log are loaded per pair of databases, and a pair that can't be read keeps what was loaded before, with
the error shown. ClickUp workspaces that refuse a question (400, 401, 403, 404) are skipped; a server error is still an
error, because an empty answer would look like tasks that are gone. The assistant's `problems` names what is missing.

## 2026-12-23: One Save, one undo

A Save that does several things (rename and move a routine, make and plan a task) reports its steps to that Save, not
to the screen, and gives one Ongedaan maken that takes them back in reverse. What somebody else does meanwhile keeps its own.

## 2026-12-23: A snapshot too big for the watch is trimmed

Wear OS takes about 100 KB per message, and the watch then kept showing an old day. The phone leaves out notes and guests of the
furthest days first, then the notes of tasks, then the furthest days. Today and the running timer always stay.

## 2026-12-23: Only main can be signed with the real key

- **The signing key belongs in a GitHub environment, `release`, that only `main` can use.** As a
  repository secret, any branch could be signed with it, by starting the release with `none` or by
  changing the workflow on that branch. The passwords and alias stay repository secrets: without
  the key file they are useless.
- **No approval per release,** so a release can still be made without the owner.
- **A pushed tag no longer starts a release.** A tag is not `main`, so the environment refuses it.
- **Rules on GitHub:** `main` changes only through a pull request (no approval needed) and can't be
  force-pushed or deleted; `v*` tags can't be moved or deleted.
- **A build-only run (`none`) on another branch still makes the Windows Dev installer;** GitHub refuses
  its Android part. To try a branch, use the files of its pull request.

## 2026-12-23: What belongs together merges as one value

Settings and planning changed on two devices at the same time are merged field by field. A task's planned start
and end, and the calendar and event of a meeting link, are now one value in that merge (`merge3.js`, `SyncMerge`):
apart they could become a start from one device with the end of the other, or a link to an event that doesn't
exist. The last one saved wins whole. The stored format stays the same.

## 2026-12-23: Sign-ins the phone can't read are tried again, and kept apart from signing out

Android's keystore can fail for a moment. The phone now tries to read its sign-ins again with every refresh in the
background. Somebody who signs in while they stay unreadable gets a new file (before, that sign-in was gone at the
next start), and the same account keeps what was loaded and what still had to be sent.

## 2026-12-23: The PC keeps a changed task over an older answer, as the phone does

Notion's list can lag behind a change for a moment. A task's new day, title or status is laid over every load
until two minutes after it was saved (`taskEdits.js`, as `TaskEdits` on Android), so it no longer jumps back.

## 2026-12-23: The website's privacy page is made from PRIVACY.md

The page had fallen behind (Google Tasks times, the watch, what an assistant can do). `windows/scripts/privacy.mjs`
now makes `web/public/privacy.html` from `PRIVACY.md`, and a test fails when the two differ.

## 2026-12-23: The code of a sign-in is sealed on its way back

A sign-in ends at an address on the device (`planner://auth`, `127.0.0.1`), which another app could listen to.
The code from Google, Notion or ClickUp now goes there sealed with the service and the challenge of that
sign-in. Only the worker can open it, and only for the app that has the verifier. The addresses and what the
apps send stay the same, so older versions keep working.

## 2026-12-23: An assistant is told what couldn't be read

A calendar or project that failed was left out of the answer without a word, so an assistant could say "you're free".
`problems` names it now, and when every calendar fails the tool answers with an error. Arguments are checked
against the tool's own schema first, and a day that doesn't exist (30 February) is refused, not moved.

## 2026-12-23: Planning over several days keeps its last day

A task planned from one day to a later one could be saved with its end on the first day. The forms keep
the end day apart from the end time (`planFields.js`, `PlanForm.kt`), and moving the start moves the end along.
A planning that runs past midnight is marked as such (`night`) while its hours are changed, so stepping back over
midnight doesn't cut it off.

## 2026-12-23: On the PC an all-day event takes no tasks either

As on the phone: an all-day event is no moment to work, so no task can be linked to it, and a meeting made
all-day lets its tasks go. Undo gives them back, except a task that was planned or linked elsewhere since.

## 2026-12-23: Small screens: the month scrolls, watch buttons are text only

On a phone on its side the month's weeks keep a readable height and the grid scrolls. On a watch under 210 dp the
button at the bottom has no icon, so its label fits. The text and tick on a colour of someone's choice are black or
white, whichever reads best (`readableOn`).

## 2026-12-23: A widget always shows the running timer

The Time widget's project filter also hid the timer that runs, while the notification showed it. The filter now
only decides about finished time.

## 2026-12-23: An edit of a Toggl entry sends only what was changed

Toggl is loaded every few minutes, and a save wrote every field from that copy: a timer stopped elsewhere
was sent as still running, and an end or project changed in Toggl was put back. Now only what differs from
the entry the form was filled from is sent (`togglChanges`, `Toggl.editBody`), and never the stop or
duration of a running timer.

## 2026-12-23: A link to a meeting is only dropped with the latest planning

A meeting that is gone, declined or all day takes its tasks' links along. Another device may have put the task
in another meeting meanwhile, so the planning is fetched first and only the same link is dropped. Without an
answer the link stays until the next load.

## 2026-12-22: What a load brings never undoes a timer changed meanwhile (phone)

A refresh takes seconds. A timer started, stopped or edited in that time wasn't in its answer and came back or
disappeared. `ListEdits` keeps what Planner changed in the time entries (Notion and Toggl) for ten minutes and
lays it over a load that started before the change. It is noted before it shows, and cleared at sign-out.

## 2026-12-22: The watch only takes a reminder's button from its own notifications

`MainActivity` of the watch app has to be open to other apps (tiles, the app list). What a reminder's button
or a complication does goes through `TapActivity`, an alias other apps can't open. A start from a tile only
counts when the phone offers it; an old tile opens the list of what can be started.

## 2026-12-22: Workflows of others are pinned, test runs can't write

Actions that aren't GitHub's own are pinned to a commit (with the version in a comment, so Dependabot still updates
them). The emulator tests and AI testers run with a read-only token; a last job without code from the
branch publishes the results.

## 2026-12-22: Google being unavailable is no sign-out and no "not set up"

When Google can't check a sign-in now (429 or 5xx) the server answers 502 `service_error`. Before, it was a 401
(the apps asked to sign in again). Not a 503: the apps read that as "not set up here".

## 2026-12-22: A changed "Altijd inplannen" routine keeps its past in the calendar

A routine's series has a fixed id, so writing it again made it start today and its past blocks went. The
fixed id stays (every device finds the series by it). Before Planner writes a series again or removes it
(a pause, "Altijd inplannen" off, a time gone, another calendar), it copies what has passed:

- One series that ends at the last block that passed, without the days that were deleted, and an event
  for each day that was moved or changed (`pastCopies`, the same on Android).
- The copies have fixed ids too (the series' id plus its start), so a second try writes the same events.
  They belong to the routine (`plannerRoutine`) but not to a time of it (`plannerRoutineAt`).
- The series that is written starts at its first moment still to come, so what has begun today is kept once,
  not twice. A moment that was moved ahead stays too while the routine goes on.
- Google can't be asked what passed: the series is left as it was, with a message. Without a connection
  the change goes on as before and the past is not kept (issue 441).
- Deleting the routine still takes its past along.

## 2026-12-22: A form with unsaved changes is never replaced without asking

On the phone everything that opens an event, a task or a time entry goes through one check
(`replacing`, guarded by `OpenFormRuleTest`). A timer that starts leaves a form with unsaved changes
open, on the phone and on the PC: the timer bar shows the timer (`panelAfterStart`).

## 2026-12-22: A change of a slot, a timer or a routine goes on the copy the service has now

Every device keeps a copy that can be minutes old, and wrote whole things from it. Now:

- **A slot's task list** is read from Google first and the change is made on that list: what another
  device added stays, what it took out stays out (`rebaseSlotItems`, Android `Slots.rebase`). Text
  somebody else wrote in the event stays around Planner's own lines. Google can't be asked within 4
  seconds: the copy shown is used, as before.
- **A time entry and a routine** are saved with only the fields that differ from what the form opened
  with (`mergeRoutine`, Android `Routines.merge`).
- **One at a time**: changes of the same slot or time entry wait for each other (`inTurn`), so an edit
  that is still being checked can't land after a Stop pressed later.
- **An "Altijd inplannen" series** is only written when its event changes; other changes of the routine
  leave it alone. Each time of a routine is a series of its own: one that can't be read or written
  doesn't stop the others, and a missing one is looked for by itself.
- **A routine that counts** reads today's page first (4 seconds at most) and adds one to that number.
- **A deleted series stays deleted** when it was deleted after the routine, as this device knows it,
  was last changed in Notion: another device took it out and this one hasn't loaded that yet, or it was
  deleted in Google. A later change of the routine brings a missing one back at the next load.
- **A routine is read from Notion before it is saved** or its category's calendar changes (4 seconds
  at most): the form's change goes on that, and the series follow from it.
- **An open form follows its entry** where nothing was typed (`followForm`, Android
  `TimeTracking.follow`), so a timer stopped elsewhere keeps its end.
- **A slot with text of your own** stays when one task is left, as the event would take that text along.
- **The connector switches from one running timer only.** When several run it stops none and asks.
- **A supply** changes by an amount (one tick, one pack) on the number Notion has now.
- **A running timer's form never carries an end** (`editedTimes`).
- **Splitting a slot** starts from the slot Google has; one with a text of your own stays, without tasks.
- **An event with a change waiting for the connection** is newest as shown here, not as Google has it.
- **One start at a time** from the widgets and the watch (`startOnce`): a second tap starts no second timer.
- **An optional Notion column is looked for again before it is added**, and a select column is added
  without `options`: an empty list removes every option of a column that is already there.
- **A task leaves its old slot only once the new one has it** (PC and phone). Refused or deleted
  elsewhere, nothing was written yet, so nothing has to be put back from an older copy.
- **Nothing outside the app replaces a form with changes on the phone without asking.** A reminder, widget,
  shortcut, shared text or calendar file asks "Wijzigingen weggooien?" first, and the form it opens is a new
  one: a form never keeps its text while its event or entry changes.
- **A change of guests is written as a change:** who was added, taken out or made optional since the form
  opened, on the list Google has at that moment, or on the list as shown while a change of it waits to be sent.
- **Calendar sync moves the copy of a moved event** instead of making a new one (one for one; several moved
  occurrences of a series are made again), so links and reminders on the copy stay.
- **The phone's offline copy is saved a second after every change,** as the PC's, not only after a load: Android
  can stop the app at any moment. Stop for a timer the phone doesn't know asks Notion before it calls it gone.
- **An answer closes only the panel that asked** (`samePanel`, `lib/leaveGuard.js`), and every form that saves
  with a button asks before unsaved changes are lost.
- **A calendar sync copy belongs to the sync:** the connector changes only its reminders.
- **A copy moves along with one day of a series only from that day's original time** (calendar sync):
  a cancelled day and a new one in the window share their id, but aren't the same meeting.
- **A task follows its meeting only after the links are read from the server.** No answer: it stays.
- **An event's files** are added and taken out on the list Google has now (`rebaseAttachments`).
- **A Notion date with an end keeps its length** when its start changes (`keepDateEnd`, Android
  `TaskProps.keepEnd`): the forms show the start only. Undo writes the old date whole.
- **A reminder's button counts for the reminder's own day**, also after midnight.
- **A series ended elsewhere after an offline change was made** isn't brought back by it (2 minutes'
  margin for clocks that differ).
- **A page written while the routines load** keeps what was written (`keepWritten`): the load may have
  read it from before.
- **Settings and planning**: a save without an answer is remembered (`lost`). When the server turns
  out to have it, what changed since is compared with that, so an undo stays an undo.
- **Undo of a time entry** compares with what was saved, not with what is on screen: a load right
  after a save can still bring the old text.
- **The phone never lets OkHttp send a create again by itself** (`OneShot` in `data/api/Http.kt`). A
  connection that drops after the call was sent counts as no answer; the offline queue then looks for
  the item before it makes it. Reads and changes, which can safely be sent twice, are still retried.

## 2026-12-22: Planner leaves a routine's series alone unless the routine changes

Once per session Planner writes the "Altijd inplannen" series it doesn't see in the calendar. "Not seen"
often only meant "not in the loaded weeks", and writing it again made it start today. Now an existing
series is only read; it is written when Google doesn't have it, or has it as deleted from before the
routine's last change (see above). A change of the
routine itself is still written as before.

On the phone every change now runs outside the screen (`PlannerViewModel.write`, the app's own scope),
and the offline queue finishes a write that is under way (`Outbox.request`). A screen that closes no
longer takes its change with it.

## 2026-12-22: The server keeps the id of a disconnected account

Extra accounts connected before 3.15.1 have a random id that can't be made again from the account, so
connecting one again gave it another id and its projects lost it. Wim agreed that the server keeps, per
service, two codes for a disconnected account: the id made from the account and the id it had. No name,
address or sign-in. "Delete my data" removes them. An account disconnected before this change isn't known.

## 2026-12-22: Connecting an account wins from a disconnect that still waits

Ids are permanent, so connecting an account again gives it the id it had. A disconnect of that id made
without a connection would then remove it on every device at the next sync. The latest choice counts:
connecting drops the waiting disconnect (Android did this already). An account list the server was asked
for before such a change is asked for again instead of used.

## 2026-12-22: an unfinished planned task on today is separate from its old day, not one bar

Wim, about a task drawn as one bar over 21 and 22 December: it must not stretch over the days. The item
on the task's own day and the one on today had the same key, and the layout joins equal keys into one
bar, also over the days between. The one on today now has its own key (`dayBlocks`,
`AgendaItem.barKey`). Rejected by Wim the same day: repeating it on every day between ("just on today
with date in red, no need to repeat it"). Unchanged: on its own day it fades after that day (2026-12-12).

## 2026-12-22: The root causes behind the last sync bugs: permanent account ids, storage that is always current

Five audit rounds kept finding new cases of the same three causes. Wim asked to fix the causes.

- **An account id is one account's for good.** The first account of a service always got the id "0",
  whoever it was, so a project could end up reading someone else's account after a swap. "0" now stays
  with the account that had it first; any other account gets an id made from who it is. Rejected:
  renaming every "0" (each project, on every device and in every older app version, refers to it).
- **Settings, planning and sign-ins live in one Durable Object per Google account**, not in Workers KV,
  which can answer with an older version for up to a minute. It also does one thing at a time per
  account, so two devices can't use up each other's renewal token. Same addresses and formats, so older
  apps notice nothing.
- **Taken over when first read, with a copy kept in KV.** Rejected: moving everything at once (a
  half-finished move is hard to repair), and stopping with KV (there would be no way back).
- **When the storage can't be reached the server says so** (503). It never goes around it to KV: that
  would bring the old problem back at the worst moment.
- **The offline queue knows what the service last said** for tasks and time entries too, so changes to
  different fields on two devices both stay. It only ever allows writing a field nobody else touched;
  where it doesn't know, the times decide as before.
- **Changing a series stops when Google doesn't say which days were deleted.** It went on as if there
  were none, and those days came back.

## 2026-12-22: Fifth audit round: monthly series move by their rule

- **A monthly or yearly series moves by its rule, not by days.** Every occurrence goes to the new
  rule's day, as many months on as the dragged one. A fixed number of days is wrong as soon as months
  differ in length or the weekday count changes.
- **A lost create is only taken for an item found there when it can't be anything else**: same name and
  everything else written equal, and not an item the queue made or saw already.
- **A request belongs to the main account it started under** (Android). When another one signs in
  meanwhile it isn't sent, or repeated, with the new token.

## 2026-12-22: Fourth audit round: the offline queue compares fields

Earlier rounds fixed cases; this one looked for what they share. The same on every platform.

- **The offline queue compares fields.** A waiting write keeps what the item said before and what an
  earlier try sent. Before sending, each field is compared with those; only a field that matches none
  was changed by somebody else, and only then the times decide. Rejected: comparing the time of the
  last edit, as until now. Our own lost answer, a minute's rounding and another field all looked like
  somebody else's change.
- **A temporary id never leaves the device.** A write that names one waits for the real one.
- **Stopping a timer** writes only what stopping changes, on top of the entry as it is then.
- **Lists in the settings merge per item**, by what names the item, and what this version of the app
  doesn't know stays. The stored format is the same.
- **Ids of occurrences**: Google puts the original start in them, so a series that moves or splits
  renames them. Task links and the note follow, and days deleted on their own go into the rule as
  exceptions, because Google forgets them.
- **An extra account keeps its id** when it signs in again (derived from the account on the server).
  The first account keeps the id "0": changing that changes the stored format. Instead a waiting
  write remembers whose it is.
- **After signing out**, an action that was busy stops instead of going on in the next account.

## 2026-12-22: Third audit round: order of changes, seconds, ticks, all-day copies

Reviewers who had not seen the earlier findings went over the code after the second round. The same
on every platform, unless it says otherwise:

- **A timer started on a bad connection was still made twice**: Notion drops the seconds of a time,
  so the check of the second round didn't recognize it. Times now match to the minute.
- **Changes to one item are sent one after another.** A slow first change that got no answer was
  kept behind a newer one that had already arrived, and then undid it. Other items don't wait.
- **A routine ticked offline** was counted twice after it was sent, and the next tick failed: the
  routines kept the temporary id. They now get the real one, and a load only keeps a temporary tick
  while it waits.
- **Android: signing out while a change was being sent** without an answer kept that change in the
  queue of the next account. The people and the Time list of the old account also stayed in memory.
- **Server: settings after "Delete your data"**: the server hid that the document was gone behind a
  general error, so other devices never saved again.
- **Server: all-day copies between calendars in different time zones** were made and deleted in turns
  or stood there twice at the edge of the window.
- **Server: the AI connector no longer changes or deletes a whole series.** It could when it was
  given the series' id. Rejected: a confirmation by the assistant, which it could give itself.
- **Server: the last result of the calendar sync has its own key**, so a run that ends just after Off
  can't put the sign-in back.

## 2026-12-22: Second audit round: lost answers, a new device, an expired sign-in

An independent second look at sync, accounts and data loss. The same on every platform, unless it
says otherwise:

- **No more double items in Notion, ClickUp and Google Tasks.** When the service made an item but its
  answer was lost, sending it again made a second one. The first audit left this open, because these
  services take no id from the app. The app now looks for the item before it sends it again (spec
  section 6, "Offline"). Everything written must match: too strict only means the old behaviour,
  too loose would write a new item's changes over another one. Rejected: a hidden mark in the title
  or description (visible to everyone in the workspace), and an extra Notion column (changes the
  person's database).
- **Deleted before the answer was known:** an item or event that was made without an answer and then
  deleted offline came back later. It is now deleted when it turns out to exist.
- **Moved before the answer was known:** such an event ended up in both calendars.
- **PC and website: a new device** that changed a setting before its first sync put its own empty
  project list over the account's. It now merges against the empty document, as Android did.
- **PC and website: an expired main sign-in** made the app think every other account was gone, and
  changes that waited for those accounts were dropped. They now wait.
- **Website: the server's "timeout" answer** counts as no answer, as was meant on 2026-12-04; the
  change waits instead of showing an error.
- **Calendar sync (server):** only an event whose description starts with the sync label is a copy, as
  in the Apps Script. An event with a copy's text pasted further on could be deleted.

Left as it is: an item made without an answer and changed by someone else in the service before the
app is back no longer matches, and is made again.

## 2026-12-22: Rare cases with repeating events, undo offline and deleted data

A second look at the changes of this day found cases at the edges. The same on every platform,
unless it says otherwise:

- **A series keeps its own time zone** when its time changes or it is split. It used to get the
  device's, so a series from New York shifted in the weeks when only one side changed the clock. The
  days in the rule are counted on that zone's calendar.
- **"This and following" without a new time**, from an occurrence that was moved on its own, starts
  the new series where the series had it, not at the moved time.
- **A fifth Monday becomes the last one** (`-1MO`) when a monthly series moves there: `5MO` would
  skip the months without one.
- **Undo of a delete without a connection** queues the whole event under its own id instead of a
  change to an event Google may never have had.
- **A document the server lost is made again** after the server said so for 6 minutes
  (`GONE_MS`). Before, that device never saved again. The wait is longer than the 5 minutes the
  server may still accept a sign-in after "Delete your data", so a device that hasn't signed in
  again can't bring deleted data back.
- **"Delete your data" sends what waits first** and says how many changes would be lost.
- **"Delete your data" during a calendar sync** no longer leaves a result of that run on the server:
  a run writes only while its lock is there, and the lock goes with the data.
- **Calendar links:** the zone in the link (`ctz`) wins over the UTC its times are written in.
- **PC and website:** tasks linked to an event stay linked when it goes to another calendar, and the
  number of waiting changes follows what another tab sent.
- **Phone:** a Toggl entry asks before its end moves to the next day (as a Notion entry does), and
  an account that is being disconnected no longer comes back from a list asked for just before.

Known and left as it is: "this and following" gives the later occurrences new ids in Google, so a
task linked to one of those later meetings loses the link.

## 2026-12-22: The PC and website in a smaller window

Every screen was looked at in four sizes and four languages. Between 900 and about 1200 px, with
the Taken list beside the calendar, the toolbar did not fit: the period was squeezed away, and in
German the views ran over the list's title. There the views other than the chosen one now show
their icon (as in the phone-width row) and Vandaag is an icon; below 1024 px the side panel is
360 px instead of 420. Also: a planning label without room for its day drops out whole, "running
low" takes a second line, a long project name no longer pushes its arrows down, and long button
names in a narrow panel wrap instead of being cut off.

## 2026-12-22: Busy services, long lists and renamed Notion statuses

- **Too many calls at once** (429, Notion's 529, Google's 403 for it) used to be an error at once,
  so a refresh of many projects could miss one. A call is now made again after the wait the service
  asks for (at most 8 seconds, twice at most; without one after 1 and 2 seconds). The service did
  nothing with such a call, so writes are repeated too. Not for Toggl (its limit lasts an hour) and
  ClickUp only when it says how long (`retry.js`, `retry.cjs`, Android `Retry.kt`, the MCP tools).
- **ClickUp lists over 100 tasks:** a full page without `last_page` is no longer taken as the last.
- **What "done" means in Notion** is the same everywhere: the status group by its name, else the
  last of Notion's three groups (`completeGroups`). The PC and the MCP tools knew only the name, and
  the phone took a group called "Incomplete" for done.
- **A Notion database with several data sources** can't be read with the API version Planner uses;
  the message now says so in the app's language. Moving to the newer API is a change of its own.

## 2026-12-22: Your data on Planner's server can be deleted

There was no way to remove what the server keeps: signing out leaves it for the other devices. The
main Google account's page now has **Delete your data from Planner's server** on the PC, the website
and the phone (`DELETE /sync/all`, `worker/src/forget.js`; `deleteServerData` in both apps). The
server deletes first and revokes the Google access last, so a failed step can be repeated.

A device that was not told about it must not put its copy back, so `saveDoc` now refuses a save that
builds on a document the server doesn't have (503; the app keeps trying, also in the rare case
where Cloudflare's storage lags behind a first save). A first save (base 0) is always taken.

## 2026-12-22: Build tools updated for known security warnings

Vite 6.4.6 (a hole in its development server), semver 7.8.6 and Electron 45.8.2. `electron-updater`
and `app-builder-lib` still ask for an older semver, so `overrides` in `windows/package.json` gives
them the fixed one; it can go once they ask for it themselves. What stays open is `tar`, `plist`
and `minimatch` inside electron-builder: there is no fixed electron-builder 26 yet, they are not in
the installed app, and they only unpack electron-builder's own downloads on GitHub's build machine.
## 2026-12-22: Android: forms survive a rotation, and only Planner's own taps act

Found in the same audit, on the phone:

- **Taps.** `MainActivity` has to be open to other apps (sign-in links, sharing, calendar files), so
  any app could also start it with Planner's own extras and start or stop a timer. Those extras now
  count only through `.TapActivity`, a manifest alias that is not exported; notifications, widgets
  and launcher shortcuts use it (`MainActivity.tap`).
- **An event outside the loaded weeks** (a birthday's reminder) is read by itself when it is tapped
  (`openEvent`), instead of nothing happening.
- **Rotation.** The routine form, "saving" and what a form was opened with are kept
  (`rememberKept`), so nothing typed is lost and a save can't be sent twice.
- **A task changed elsewhere** while its form is open: only the fields changed in the form are saved
  (`FormRebase`), as the PC already did. Before, saving put a ClickUp status back.
- **A time entry over midnight** keeps its end on the next day when it is edited
  (`TimeTracking.editedEnd`).

## 2026-12-22: Events over midnight, undo of a delete, and calendar files

Found in the same audit, on the PC, the website and the phone:

- **An event that runs past midnight** keeps its length and its real start when the part after
  midnight is dragged (`Planning.dropMinute` / `dropStart` with `overMidnight`). Before, the drag
  counted from 0:00 and moved the start by hours. On the PC only its last part can be resized.
- **Undo of a deleted event** brings the same event back (`reviveEvent`: status `confirmed` on the
  id Google still knows), so its guests, video call and place in a series stay. Only when Google
  has really lost it, a full copy is made. Links with tasks come back too.
- **Calendar files** keep the time zone of a repeating event, so a series from New York stays right
  when the clocks change there and not here. What could not be added stays in the list, so trying
  again doesn't add the rest twice.
- **Undoing a stopped Toggl timer** says so when the stopped entry could not be removed.
- **After 23:00** a new event is proposed at 0:00 tomorrow, no longer at a time of today that has passed.

## 2026-12-22: A repeating event moves with its days, and a split keeps everything

Found in the audit, on the PC, the website and the phone (`lib/recurring.js`, `Recurrence.kt`):

- **Another day.** Google keeps the repeat rule as it is written. Moving "every Monday" to Wednesday
  for all events moved only the first date, so the series kept coming on Monday. The days in the
  rule now move by the same number of days (weekdays, the day of the month, "the second Monday"),
  and so does the end (`UNTIL`), so the series keeps as many occurrences.
- **This and following** starts a new series. It now takes along the project, the linked meeting
  note, the routine, the video call and focus time or out of office, and on the PC also the edits
  to the place, reminders, colour and project that were lost.
- **A moved occurrence** counts at its own place in the series (`originalStart`), so "this and
  following" no longer leaves or removes one too many.
- **From the first occurrence on** is the whole series: a rule can't end before it starts.
- **All-day series:** the phone ends one on a day (Google refuses a moment), and the length is
  counted in days on the clock, also when the clock changes in between.
- **Another calendar (PC and website):** Google moves a series, never one occurrence. "All" moves the
  series; "this event" makes an event of its own in the other calendar and removes the occurrence.

## 2026-12-22: Android: a backup, a late answer and reminders stay with their own account

The same audit, on the phone:

- **Backup.** Android puts the settings back on a new phone, but not the sign-in. Someone who then
  signed in with another account saw the first account's settings, and the next change merged them
  into theirs. The stored document now notes whose it is (`settings_owner`, a hash of the address,
  because this file is in the backup). `DocSyncer.claim` forgets a synced document of another or an
  unknown account; settings made before any sign-in still go along.
- **A late answer** (token renewal, account list, profile) that arrives after a sign-out or a
  disconnect is dropped (`Accounts.session`, `justGone`, `ProfileStore.cleared`).
- **Reminders** of the account that left: those that show, the snoozes and the alarms go at the
  sign-out (`Notifications.forget`), and the watch gets an empty list.
- **Signing out** sends what still waits first, and the question says how many changes would be lost.
- Tasks of an extra account that was disconnected go away; one that has to sign in again keeps them.
- Not changed: a new Notion or ClickUp item whose answer got lost (timeout) can be made twice when
  it is sent again. Neither service accepts an id of ours, and losing the item is worse.

## 2026-12-22: One account's data never reaches the next, also with two tabs open

Found in the audit, all around changing the main Google account on one PC or browser:

- **Two tabs of the website.** A tab that stayed open while another tab signed out and in with
  another account wrote the first account's settings into the second account's document. Every main
  sign-in now has a random name in the browser (`planner.session`). A tab keeps the name it started
  with; when it differs it stores nothing, asks nothing and loads again.
- **A late answer.** A token renewal, account sync or load that was still running at the sign-out
  signed the device in again or put the old account's data back. The sign-ins check the session after
  every wait (`alive` in `webSession.js` and `auth.cjs`), and the store ends every running request
  (`lib/sessionGate.js`).
- **Reminders** of the account that left still came, because their timers kept running.
- **Offline changes** (`lib/outbox.js`): two windows overwrote each other's queue or sent it twice.
  The queue is read again before every change, and one window at a time sends it (Web Locks).
- **Signing out** first sends what still waits, and the question says how many changes would be lost.
- **Full storage:** the offline copy (`planner.cache`) makes room for unsent changes.

## 2026-12-22: Calendar sync in both directions, and several rules into one calendar

Found in the audit: two sync rules into the same calendar shared its label, and each deleted the
other's copies on every run; a sync in both directions copied the copies back, so every event
doubled. Now rules with the same destination and label are planned as one, and a copy is not copied
to a calendar it comes from: when the event it was made of is in that calendar, or when that
calendar is the only source it can have. Doubles made before are removed on the next run. In a
circle of three or more calendars a copy goes one step only, because a copy doesn't say where it
started. The copies' description keeps the format of the Apps Script.

## 2026-12-21: A release checks CI once, and CI on main tests only the newest commit

Three changes merged one after another made a release give up: CI ran on `main` for each of them,
and the release waited (up to 20 minutes) on a runner for the run on its own commit. That waiting
cost Actions minutes, and so did testing commits that were replaced minutes later. Now:
- CI on `main` cancels an older run as soon as a newer commit arrives, as on pull requests, so a
  burst of merges only tests the newest commit.
- The release checks CI on its commit once. Green: it builds. Still running, or stopped because
  newer changes arrived: it stops within a minute and asks to run the release again once CI on the
  newest commit of `main` is green. Failed: it refuses, as before.

Wim's goal: no test runs twice and no runner sits waiting. Rejected: a longer wait (still billed
while waiting) and starting the release from CI's completion (a release needs its patch/minor/major
choice, which a CI run can't pass on).

## 2026-12-21: Tests and lint run once on GitHub, not at every step

A Claude session runs the tests and lint before it opens a pull request, and CI used to run them
again on that pull request, again on `main` after the merge and once more in the release workflow.
Now:
- A pull request from a Claude session (branch `claude/…`) only builds: the Dev installer, the debug APKs and the website. CI on a pull request also runs only the parts it touches (`windows/`, `worker/`, `android/`; a change to docs alone runs none), decided by a small job in the workflow itself rather than a third-party action.
- Tests and lint still run on every push to `main` (the check after a merge, which also catches two
  pull requests that only break together), on Dependabot's pull requests and on anyone else's.
- The release workflow no longer runs them. It refuses to publish unless CI passed on that commit
  of `main`, and waits up to 20 minutes while that run is still busy.

Wim's choice, to save Actions minutes and waiting time. Rejected: dropping the check on `main` too
(nothing would then test Dependabot updates, or pull requests that only break together).

## 2026-12-18: Advanced settings behind a switch

- Wim's request, phone and PC/website: settings few people need show only after a switch. In
  Tijdregistratie, "Facturatie bijhouden" holds Status na facturatie and Meteen gefactureerd bij
  stoppen; "Timer aan taak koppelen" holds Koppeling met de taak and Verplicht. A switch is on
  when its value is set (existing projects keep theirs); off clears the values. No new keys in the
  synced settings. A routine's Blijven herinneren is hidden instead of greyed while Herinneren is off, like
  Voorraad's fields under Voorraad bijhouden. A "Status bij voltooien" switch was left out: Planner
  keeps asking once when several done statuses exist (2026-12-11).

## 2026-12-15: Material 3 tooltips and press shapes on Android

- The Android app's icon-only buttons show their label in a tooltip on long press (`IconTooltip`
  in `ui/components/Common.kt`) and use Material's press shape (`IconButtonDefaults.shapes()`);
  text buttons use `ButtonDefaults.shapes()`. Nothing changes at rest. The Windows app and website
  are unchanged.

## 2026-12-08: Invoiced time entries

Wim's request, every platform. The invoiced state is a value of the time database's own status
property ("Gefactureerde tijdsregistratie"), next to the running and done values, not a separate
checkbox property: most time databases already have it as a status, and Tijd's Status filter
already lists it. Two new optional keys in the project's `time`, `invoiced` and `invoiceOnStop`,
written only once set (older documents stay as they were; older app versions ignore them and stop
timers with the done value). Tijd's "show invoiced entries" is a device-only filter like the
others: off lights the filter mark and Wissen turns it back on. Recent asks Notion for done or
invoiced entries, so a timer invoiced at stop still shows there.

## 2026-12-08: A time slot calendar per project; the calendar filter has no projects

Wim: "Just a setting for each project: where are its timeslots saved in Google calendar. And maybe
also a default busy/free setting for each." Several projects may share a calendar and there is no
default. Each project in the synced settings gets `slotCal` (a calendar id or null) and
`slotFree` (new slots show as free); the one top-level `slotCal` stays in the document for older
apps, and a project without its own `slotCal` key takes it when read, so nothing has to be set up
again. Because a calendar may now also hold ordinary events, an event only counts as a slot in a
project's slot calendar when Planner wrote it as one (the `Tijdslot van de Planner` line) or when
it is named after a project that keeps its slots there; events without guests in the old Planner
calendar that match neither stay plain events. A project without a slot calendar makes no slot:
two of its tasks dropped together stay two tasks, and the slot forms say where to choose one.
Wim then took the projects out of the calendar's Agenda filter ("It's up to the user to organise
their timeslot calendars"): the filter lists calendars only, a project's slot calendar is a row
even when it is off in Settings, and planned tasks show for every project. The old `hidden` flag
of a project stays in the document but nothing reads it any more (also not the widgets, the watch
or the MCP server's `list_tasks`).

## 2026-12-07: Out of office, focus time and working location from Google Calendar

Wim: "Can you also include support for absence events and if possible locations? Google
calendar", "Only for supported calendars of course (work?)". Planner already read out of office
and focus time but showed them as plain events; working locations were not read. All three are now
read, shown as Google Calendar shows them and can be made and edited (spec, "Afwezig, Focustijd,
Werklocatie"). Google takes them only on the primary calendar of some accounts (Google Workspace).
Planner can't ask Google whether an account is a work account, so it offers them on your own
primary calendar whose address is not a gmail.com or googlemail.com address; if Google still
refuses, the error shows as any other save error. Decline new invitations uses Google's
`declineOnlyNewConflictingInvitations`, never declining meetings already accepted.

## 2026-12-06: A timer's description is its title, everywhere

Wim: "Op desktop mag Beschrijving van een timer een titelveld worden zoals bij events en taken
[...] En je mag dat titel noemen hoor, ook in instellingen." The description of a time entry is
already the Notion page's title (and Toggl's description), so every timer form shows it as the
heading edited in place, as events and tasks do: the new-timer form and the stop form on
Windows/web (`TitleInput`), the new-timer sheet and the "Titel nodig" stop sheet on Android
(`PlainField` in headline style), next to the logged entry and Toggl entry that already did. The
word "Beschrijving" is gone for timers in every language: "Titel", "Titel toevoegen", "(geen
titel)", "Dit project vraagt een titel." The project setting was already "Titel verplicht".
Event descriptions keep their name. The stored settings key (`descriptionRequired`) is unchanged.

## 2026-12-06: Widget lists keep their scroll position (fixed row ids)

Wim saw the Planning widget jump back to the top while he scrolled, around a refresh. A widget
list that is drawn again only returns to its place when its rows have stable ids of 0 or more
(Android's `AbsListView` saves the first row's id and restores only a non-negative one; Glance's
docs say the same about `itemId`). The rows had none (Glance counts them, negative) or task ids
from `hashCode` (negative for half of them). Every row of the three scrolling widget lists now
gets an id from its own key (`WidgetData.ListIds`, a 64-bit hash, never negative, a repeat
numbered).

## 2026-12-06: Timers pick their day and times as tasks do; an end saves the time; one required mark

Wim: "Zouden we voor timers niet dezelfde manier van datum, begin en eindtijd gebruiken? En bij het
starten van een timer: als je een eindtijd invult, dan verandert het van timer starten naar
opslaan." The new-timer form, the running timer and a logged entry use the shared day-and-times
input (Windows/web `TimeFields`, Android a Wanneer row with the task planning's picker). The
separate "pick a range in the calendar" timer form is gone: that range opens the same new-timer
form, with the linked task, opdracht and extra fields it lacked. With an end the time is saved as
a stopped entry (also in Toggl Track); a required linked task is checked there too, since this
form can link one.

Wim: "Als je geen beschrijving invult, dan mag je de naam van de gekoppelde taak nemen als
paginatitel en als er geen is mag het leeg." A new entry's title is its description, else the
linked task's title, else empty. Time Tracker's date title is no longer written (an old one still
reads as empty), so an emptied description is an empty title everywhere.

Wim: required fields marked consistently, as Material 3 does: an asterisk after the field's name,
"Vul dit veld in." under an empty one when it is needed, from one shared piece per platform and
guarded by a rule test (`docs/ui-rules.md`).

## 2026-12-06: Indented dependent fields, "Titel verplicht", required linked task

Wim's request, both apps. A field that belongs to the one above it (the running and stopped values
of Statusveld, an extra field's default, the assignee, Toggl's client or project) is indented with
one shared component (`Nested`), checked by a rule test on each app. "Beschrijving verplicht" is now
"Titel verplicht" and the first setting of the time database. The linked task gets a "Verplicht"
switch like an extra field: new optional key `taskRequired` in the project's `time` (written only
once set, so older documents stay as they were; older app versions ignore it). It is checked when a
timer starts, the only moment a task can be linked: the running-timer and logged-entry screens
can't change the link, so blocking Stop would leave no way out.

## 2026-12-05: Material 3 Expressive on Android, experimental APIs included

Wim's choice, for all Android apps: use the newest Material 3 Expressive components,
experimental ones included. This replaces the kit's earlier rule of stable Compose Material 3 APIs
only. Android only: Windows and the web keep Fluent.

- Compose BOM 2026.09.00 → 2026.12.00 (Material3 1.4.0 → 1.5.0, the first stable release with the
  Expressive components, behind `@ExperimentalMaterial3ExpressiveApi`), and compileSdk 37 → 37.2,
  which the new Compose needs (targetSdk and minSdk stay).
- The theme is `MaterialExpressiveTheme` with `MotionScheme.expressive()`.
- `ConnectedChoice` was a hand-built look-alike of the connected button group (the 1.4.0 library had
  none); it is now the real one (`ToggleButton` with `ButtonGroupDefaults` connected shapes), and
  the remaining segmented buttons use it too.
- The connected buttons that aren't chosen sit on `secondaryContainer` (owner's request, same day):
  Material's default for them, `surfaceContainer`, is the settings tiles' own tone, so on a tile they
  read as plain text.
- "+" is Expressive's `FloatingActionButtonMenu` with a `ToggleFloatingActionButton` instead of the
  hand-built stack of extended FABs.
- Pull to refresh shows the Expressive loading indicator (`ui/theme/RefreshBox.kt`).
- `ExposedDropdownMenu` moved from the box's scope to an extension in 1.5.0: only an import changed.
- Not done: a split button for starting a timer (it needs a list of recent tasks the app doesn't keep
  yet).
- Risk accepted: experimental APIs may change name in a later Compose update; CI catches that at the
  update.

## 2026-12-05: Delete Notion and ClickUp tasks; the Windows app may send one ClickUp DELETE

Wim asked for a delete button for tasks of every source. Notion has no delete in its API: Planner
archives the page (`PATCH pages/{id}` with `{"archived": true}`, already allowed), which puts it in
Notion's trash. ClickUp deletes the task with `DELETE task/{id}`. The Windows app's request check
(`windows/electron/apiRequest.cjs`) allowed no DELETE to ClickUp; it now allows exactly
`DELETE task/<id>` (letters, digits, `_` and `-`) and nothing else, with tests. No new address: the
website's pass-through (`worker/src/proxy.js`) already forwarded DELETE, so the worker is unchanged.

## 2026-12-05: Change messages at high priority, expedited refresh, local edits survive loads, late reminders

Wim: the widget still lagged, showed an event deleted in Planner, and a Google task at noon gave no
notification. Changes:
- The worker sends calendar, task and time change messages at FCM high priority (normal priority
  waits for a dozing phone's maintenance window). Collapsed per type, so a burst is one message.
- The phone loads them with an expedited job (Android 12+), else an ordinary job 5 seconds later. A
  running refresh is no longer stopped by a new message; it loads once more instead (`RefreshGate`).
- A load that was running while an event was edited, created or deleted in Planner kept the old
  copy and brought the deleted event back in the app and the widgets. The repository now keeps the
  event changes of the last 10 minutes and applies them to load results (`EventEdits`).
- A reminder whose moment passed before the phone knew of the item is shown at once (once), while
  the item has not started. Google Tasks has no push, so a task given a time elsewhere can reach the
  phone up to 15 minutes later.

## 2026-12-04: Time limits everywhere, a sign-in survives one refused renewal, one writer per account on the server

Three proposals from the audit (`docs/audit/report.md`, F5, F3, F4), approved by Wim.

**Time limits (F5).** Windows, the website and the server's own calls to Google, Notion, ClickUp,
Toggl and Firebase give up after 30 seconds (`electron/timeoutFetch.cjs`, `src/lib/timeoutFetch.js`,
`worker/src/timeout.js`); Android already did (20 s to connect, 30 s to read). A request that ran
out of time is handled exactly like one without a connection, as on Android: the last known data
with the offline line, and a change waits in the outbox and is sent again. The server answers 504.
Rejected: a separate "the service is slow" message (Android has none, and the two must behave the
same); a retry inside the request (the outbox and the next refresh already retry).

**A refused renewal (F3).** Notion gives a new refresh token on every renewal, so when two renewals
cross, the slower one is refused, and Workers KV can take up to a minute to show the other one's
token everywhere. The server waited 1.5 s and then deleted the sign-in. Now the first refusal only
notes its time (KV key `tkr:<sub>:<service>[:<acct>]`, a timestamp, removed by KV after a day) and
the sign-in is deleted when the service refuses the same sign-in again at least 5 minutes later.
The price: a sign-in that really was withdrawn shows an error for about 5 minutes before the app
asks to sign in again. The note is a separate key so that writing it can never overwrite a token
another renewal just stored. Rejected: keeping the note inside the sealed sign-in (that write could
overwrite a freshly rotated token); never deleting (the app would never ask to sign in again).

**One writer per account (F4).** A save of the settings or planning document is "read, compare,
write", which Workers KV can't do in one step, so two devices saving at the same moment could both
be accepted and one change was lost. The saves of one Google account now go through a Durable
Object (`AccountWriter`, binding `WRITER`), one after the other. It keeps nothing in its own
storage: the documents stay in KV under the same keys, in the same format, at the same addresses,
so nothing is migrated and removing the binding gives back the old behaviour. `wrangler.toml`
carries the migration (`new_sqlite_classes`, the kind the Free plan allows), so a deploy from
`main` creates it; nothing to do in the Cloudflare dashboard. When the writer can't be reached a
save goes straight to KV as before. It could only be tested with a stand-in for Cloudflare here.
Rejected: moving the documents into the Durable Object as Time Tracker does (a migration of stored
data); doing the same for the sign-in index and the phone list (Low in the audit, not asked).

## 2026-12-04: Widgets follow the phone's light or dark mode

Wim compared the widgets of his apps and asked that Planner's match the others. Watchlist's,
Clauder's and Assistant's widgets go light or dark with the phone; Planner's went with Planner's
own theme setting, so with Planner set to Licht or Donker its widgets stood out. Now Planner's
widgets always follow the phone (the launcher's live Material You colours on Android 12+, the
app's light and dark palettes before that). The app's theme setting still applies to the app.

## 2026-12-04: Grouped tiles on Android, Settings as pages everywhere, own date and time fields on the desktop

Wim approved a new look for Planner on its canvas and asked to build it in both apps. On Android,
rows that belong together are grouped tiles (20dp outside, 4dp between, 2dp gaps), titles are
heavier, and Settings is a list of pages with a summary each; on Windows and the website Settings
is the same list of pages in Fluent's settings cards, with switches for on and off. Details in
`docs/design.md`. Nothing about the synced settings or the stored sign-ins changes, and there is
no new dependency.

The desktop's date and time fields were the system's (`<input type="date">`, `type="time"`,
`datetime-local`), which follow Windows or the browser and ignored Settings › Weergave ›
Datumnotatie and Tijdnotatie. They are now Planner's own text fields (`DateInput`, `TimeInput`;
reading and writing in `src/lib/format.js`). The system's date picker is kept behind the button in
the field, because a calendar to pick from is worth having and it only returns a day. A date
property of a time entry's extra fields is now a date field and a time field side by side; the
time may stay empty, which writes a day without a time.
Rejected: a date picker library (a new dependency for one field); keeping the system's fields and
changing the app's language to steer them (the format setting is separate from the language).

## 2026-12-04: No shared DESIGN.md; this app's decisions stay in this app

`DESIGN.md` was a copy of design rules shared with the sibling apps, and choices made while
working on one app ended up as rules for all of them without the owner noticing. It is removed.
This app's own design choices (Android, Windows and the website) are in `docs/design.md`;
everything else follows Material 3 (the `material-design-3-ui` skill). `CLAUDE.md` gained
"Decisions stay in this repository": a choice made for this app is never copied into the template
or another app, or written down as a rule for all apps, unless the owner asks for exactly that.
Rejected: keeping a shared design file (it turned one app's choices into rules for every app).

## 2026-12-03: Widgets are drawn by the app itself, not by a postponed background job

Wim saw the widgets still lose their data after the fix above. Glance draws a widget in a
WorkManager job (`SessionWorker`, an ordinary job, not an expedited one). Android postpones such
jobs for an app it ranks as rarely used (the "rare" and "restricted" standby buckets, battery
saver, a phone maker's own battery manager): after a restart or an app update the launcher
then shows the widget's empty start layout, for hours, although the app's saved copy is complete.
`Widgets.updateAll` now draws each placed widget in the app's own process with Glance's
`runComposition` (marked experimental in Glance 1.2) and hands the result to `AppWidgetManager`
directly; Glance's own update is only the fallback when that fails. A widget's buttons were
already intents and callbacks (no lambdas), which `runComposition` supports. The emulator flow
places a widget and checks it after a kill, an offline refresh, Doze, a restart and an update, in
the normal and in the rare and restricted buckets. No new dependency.

## 2026-12-03: Review round

A review of the server, both apps and the website. The decisions worth keeping:

- **Stricter request path check.** The Windows app's network door (`electron/apiRequest.cjs`) and
  the website's pass-through (`lib/webSession.js`) check a request's path before they build the
  address, and for Toggl only the listed writes pass (start, stop, change and delete an entry).
  The allowed hosts stay the same.
- **Only a 400 is a refusal.** `/token` and the renewal answer 400 `invalid_grant` only when the
  service refused the sign-in. A service that is busy gives 429 `rate_limited`, any other failure
  502 `service_error`. The apps sign an account out only on the 400; before, a hiccup at Google,
  Notion or ClickUp could sign someone out.
- **Week start numbering.** `weekStart` in the synced settings is 0 (Sunday) to 6 (Saturday) on
  every platform. Android wrote 7 for Sunday; it now writes 0 and every app still reads a 7 as
  Sunday, so the format every device reads did not change.
- **Signing out clears the device.** Signing out of the main Google account removes that
  account's copy of the two synced documents, the offline copy and the waiting writes from the
  device, so the next account never sees or uploads them. Nothing is deleted on the server.
- **Offline queue per account.** A write that fails blocks only the later writes of the same
  service and account, not the whole queue. Writes of an account that was disconnected are dropped.
- **E-mail address from Google's ID token.** The server reads the e-mail address from the ID
  token in Google's token answer and passes it to the app as `email`, so the app knows the
  account without one more call. The server does not store or log it.

No new dependencies, no new hosts and no change to the format of the synced documents.

## 2026-12-03: Widgets keep their data offline, one view-and-filter button on a phone

Wim saw the widgets lose their data. The cause: a load that failed (no network) kept a
calendar's old events only when the app's loaded range already covered the requested days. The
background refresh asks for today and the coming days; when the app had another month open,
an offline refresh replaced those days, and the widgets' copy of them, with nothing. A failed load
now keeps every event the phone had for those days (`LoadedSpan.keptOnError`), from the app's range
and the widgets' coming days alike: stale beats empty. The saved copy (`CacheFile`) is also written
one write at a time; two writes at once shared one temporary file and could leave half a file. The
debug build's demo mode got `network=off`, so the emulator run checks two offline restarts.
Wim also asked whether the widgets are Material You and how they look in dark mode. They used the
app's fixed palette and followed the phone's dark mode, not the app's theme setting, and the running
timer's text kept the colour of the moment it was drawn. Now Android 12+ widgets use the phone's
dynamic colours (the launcher's live colours when the theme follows the phone; a dynamic scheme
for a fixed Licht or Donker), older phones the app's palette, and the timer text has a light and a
dark colour (`RemoteViews.setColorInt`). The app's own "Dynamische kleuren" switch stays as it is:
the widgets sit among other widgets on the home screen, where Material You is what fits.
Also from Wim: widget titles are today's day and date; on a phone the view button's menu holds
the calendar filter Agenda (one icon less); the Taken sheet has no new-task button; the Taken tab doesn't drag tasks.

## 2026-12-03: The time of a Google Tasks task lives in Planner

Wim noticed that the time of a Google Tasks task does not come through. The Google Tasks API keeps
only the day of `due` and documents that a task's time can't be read or written; no other Google
API exposes it. So a time set in Google's own app can't reach Planner. A time planned in Planner
(dragging the task to an hour) is kept in the synced `plans` document next to Google's day, and
goes onto that day when the day changes in Google. No new data or network access.

## 2026-12-03: No side menu on Android, ends dragged, block actions in the event screen

Wim asked to drop the hamburger menu and chose icons in the top bar, as the PC has them: a view
button, a calendar filter button (the same filter sheet look as Taken and Tijd) and a gear for
Instellingen on every tab. He also asked to drag the length of events and slots, with the long-press
actions in the detail screen too. On Android a long press let go now selects the block: its menu
opens as a non-focusable popup, so a finger can take the round end handle at once (a focusable menu
would swallow that touch). The PC drags the block's bottom edge. Both use the same rounding
(`resizeEnd` / `Planning.resizeMinute`). A long press counts as a hold by the farthest the finger
got from where it pressed (`HoldTracker`), not the path it travelled: a real finger's jitter adds
up past the touch slop.

## 2026-12-03: Complete tasks on request, date filter in Taken

Wim asked for "Alleen onvoltooide taken" next to "Alleen taken die aan mij toegewezen zijn". A new
synced source key `openOnly` (default true, so older documents and apps keep loading open tasks
only). Switched off, complete tasks load too, but Taken shows them only when its status filter
picks their status (device-only; Wim wanted no separate "Voltooide taken tonen" switch, Google
Tasks' complete tasks have the status "Voltooid"), so nothing changes until both are chosen. Notion loads only the complete pages edited in the last 90 days, so a database with years
of finished work does not load thousands of pages (ClickUp and Google Tasks page through their own
lists as before). The calendar and reminders keep skipping complete tasks. The date filter of
Taken (deadline or planning in a period, without a date, or between two days) is device-only like
the other filters.

## 2026-12-03: Kalender, Taken and Tijd tabs, one task-source model, Toggl timers, property filters

Wim's feedback round of 2026-12-03, on Windows, the website and Android alike (calendar sync is
still desktop only):
- **Main tabs instead of a sidebar with tabs.** Kalender, Taken and Tijd are the app's main
  views; the calendar's side panel (Android: bottom sheet) holds only tasks. The chosen tab, the
  Tijd period and the new filters are device-only state, so the synced settings format only grows
  by the keys below.
- **Tijd is a board per project for a period** (week, month, custom), loaded per period instead
  of "Recent". The synced `groupByProject` is left in the document for older apps but not used.
- **One model for task sources.** "Automatisch" (guessing date properties from their names) is
  gone because a wrong guess silently put plans in the wrong place. New source keys `manual`,
  `mine`, `assignee` (Notion) and `dateIs` (ClickUp, Google Tasks); older apps keep unknown keys.
  Sources saved before keep working through the old guess until Settings writes them explicitly.
- **Opdracht becomes an extra field** (a required relation) and the description is always the
  title property, so the time database setup has fewer choices; an existing `opdracht` is moved
  into `extraProps` once, and `opdracht` is written as null.
- **Toggl timers can be started and stopped.** Two more Toggl write calls (POST a time entry, PATCH
  its stop), on the host that was already allowed; the Windows app's request check allows exactly
  those paths, and the website's server pass-through already forwarded them.
- **Notion `users/me`** is read (on the already allowed Notion API) to know who "assigned to me"
  is; nothing is stored.
- **Property filters** are computed from data the apps already load (no extra calls).

## 2026-12-03: Screenshot run for the Windows app, started by hand

Wim chose the same for the Windows apps as for the Android emulator tests: a run that only starts
by hand (Actions → Screenshots → Run workflow, or a session starts it), never on every pull
request. `.github/workflows/screenshots.yml` starts the real app on a Windows machine, walks
through the screens that need no sign-in and saves a screenshot of every step to a branch
`screenshots/<branch>` (a README table plus pictures) and as an artifact. No new dependency, as
the rules require: Planner has no Playwright, so the app is started with Chromium's
`--remote-debugging-port` and driven over the Chrome DevTools Protocol with Node's built-in
`fetch` and `WebSocket` (`windows/scripts/screenshots.mjs`, the testable logic in
`screenshots-lib.mjs`). The debugging port works because the Electron fuses only apply to the
packaged app and the run starts the app unpackaged; no security setting was changed, and the
installed app is still checked by the installer smoke test. The walk covers the first-run setup,
the sign-in card, search, the shortcuts list, Settings, dark and light, Dutch and English, the mini
timer and a narrow window; screens behind an account are out of scope until there is a demo
build. Rejected: adding Playwright (a new dependency that needs approval, for what a few DevTools
calls do), a demo mode in the Windows app (more code in the shipped app), running it on every
pull request (a Windows machine is the slow and costly part of CI) and visual-comparison
services (accounts, keys, network access).

## 2026-12-03: Emulator tests run only when started

Wim chose to run the emulator tests by hand (Actions → Run workflow, or a session starts them),
not on every pull request and push that touches `android/`: a run takes 10 to 15 minutes and most
changes don't need a device. They are used for gestures, rotation and lifecycle, and bugs that
passed unit tests but failed on the phone. The same holds for the Android template and the apps
built from it.

## 2026-11-30: Several accounts per connection; Toggl entries can be edited

Wim approved connecting more than one account per service: extra Google accounts (for their
calendars and Google Tasks) and several Notion workspaces, ClickUp accounts and Toggl accounts.
The main Google account stays the identity and is kept on each device as before; every other
account is kept by the Planner server, encrypted, under the main account, the same way Notion,
ClickUp and Toggl already were, and the server renews extra Google and Notion sign-ins itself. No
new host, dependency or secret is needed (extra Google accounts use the existing Google client).
Every source, time database and Toggl setting stores the `acct` it was picked with in the synced
settings (an optional field; missing = the first account, so older settings keep working).
Calendar sync on the server keeps using the main account only, and an event can't be moved
between calendars of different accounts (Google can't move events between accounts).

At Wim's request Toggl entries are no longer read only: the time entry panel changes the
description, Toggl project and times and deletes an entry (`PUT` and `DELETE
workspaces/{wid}/time_entries/{id}` on `api.track.toggl.com`, the same host; the website's
pass-through accepts only these two writes). Planner still starts no Toggl timers.

## 2026-11-30: Google Tasks as a third task source

Wim asked for full read and edit support for Google Tasks. It is a project source like a Notion
database or a ClickUp list (`{type: "gtasks", id, title}` in the synced settings), and it behaves
like ClickUp: Google Tasks has no planned time, only a date-only `due`, so the planning lives in
Planner's `planning` document (`plans[<task id>]`) and `due` is the deadline. It uses the existing
Google sign-in with one extra scope (`https://www.googleapis.com/auth/tasks`) and the same host as
Calendar (`www.googleapis.com/tasks/v1`), so there is no new account, server secret or network
host; the Windows door has a separate `gtasks` service so the Calendar paths stay fixed. A sign-in
from before the scope gets Google's `ACCESS_TOKEN_SCOPE_INSUFFICIENT` 403, which the apps turn into
"sign in to Google again". Apps older than this drop `gtasks` sources when they rewrite the
settings, so Windows, the website and Android are released together.

## 2026-11-29: Planning document: optional order number for meeting links

Tasks inside a meeting can be reordered by dragging (Windows, the website, Android; Windows and
the website also with Alt+↑ / Alt+↓), like tasks in a time slot. A slot keeps its order in its
description, but a meeting is never written (private tasks must not end up in a shared event), and
its linked tasks all share the meeting's time, so the old order (planning start, then title) could
not be changed. Each link in the `planning` document's `meetings` therefore gets an optional
`o` (0, 1, 2, …), written for every task of the meeting when one is dropped at its insertion line.

Backward compatible: `o` is optional, a link without it sorts after the numbered ones by planning
start, then title (the old order), and older apps ignore it. An older app that writes a link again
drops its `o`, so that task falls back to the old order; nothing else breaks. Merging stays per
link key.

## 2026-11-29: One "+" to make anything; pop-ups only for yes / no / OK (owner's request)

The owner found the apps too complicated ("veel manieren om exact hetzelfde te doen"; "Popups
enkel gebruiken voor ja/nee/ok dialogen, niet voor input, daarvoor gebruiken we de zijbalken").

- **One "+"** (top bar on Windows and the web, the + button on Android) makes Afspraak, Tijdslot,
  Taak and Timer. The other ways were removed: "+ Taak" in Taken and the board (Android: in the
  Tasks sheet and its empty state), "Nieuwe timer" on the Tijd tab and the Tijd screen, and the
  clock icon in the top bar. Timer starts now, or records the chosen range when "+" was opened
  from a time in the calendar (Android now opens that choice on a tap on a free time instead of a
  new event at once, as Windows does on a drag). The mini timer keeps "Nieuwe timer" (it has no
  "+"); the tray, the N shortcut and the widgets open "+" with the right kind.
- **Forms never in pop-ups.** Windows and the web: the new-item forms, the stop form, Tonen, Zoeken
  (the Ctrl+K palette) and Settings' Notion and ClickUp pickers are side panels. Android: new timer,
  new task, the stop questions, people, a slot's tasks, the database and ClickUp pickers and the
  colour picker are bottom sheets; the recurring-event question answers with a button each.
  Pop-ups remain for questions, the shortcut list and the system date and time pickers; Settings
  is a side panel too: every panel on the desktop shares one design (`SidePanel`).

No new dependencies (Material 3's `ModalBottomSheet` is in the existing library), hosts,
permissions or data format changes.

## 2026-11-29: Time Tracker parity: earlier drops reversed, settings format extended (owner's approval)

The owner asked for full parity with Time Tracker for Notion (presets excepted) and reversed the
drops of 2026-11-28 ("what Time Tracker's Windows app parts were dropped" and "no Dynamic color" in
`DESIGN.md`). Added on Windows, the website and Android with the same behaviour:

- **Recent** (the last 15 stopped entries of all time projects, ▶ to start one again, open in Notion,
  delete, Retry when it can't load) and **Lopende timers** when more than one runs, with "Hier
  verdergaan" (device-only: which running timer this device shows).
- **Synced settings format extended** with Time Tracker's keys `dateFormat`, `timeFormat`,
  `showNotionLink` and `showArchiveAction` (same options and defaults; older apps ignore and keep
  them). The date format also names a timer without a description.
- **Windows only:** the mini timer is back as a compact mode of the same window (not a second
  window, so one poll and one set of notifications), with "Mini-timer altijd bovenop"
  (device-only) and Mica on Windows 11 22H2+. The security setup is unchanged. The top bar's
  refresh button is also on the website.
- **Android:** the timer notification shows on the lock screen (`VISIBILITY_PUBLIC`) and a Dynamic
  color switch (Android 12+, device-only, off by default).
- Notion **Pagina's kiezen** while connected (Notion's own page picker, the existing sign-in).

Not done, on purpose: presets (excluded by the owner); turning sync off per device (sync is a basic
function per Google account that also carries the Notion and ClickUp connections and the ClickUp
planning, spec section 3, so a device without it would lose those); deleting the synced settings
(without "sync off" the device would upload them again at once, and it would need a new server
endpoint). No new dependencies, hosts or permissions.

## 2026-11-29: Settings format extended with extra fields for time tracking (owner's approval)

For parity with Time Tracker for Notion, the owner approved extending the synced settings: a
project's `time` gets `extraProps: [{propName, type, required, defaultValue}]` (at most five), the
shape Time Tracker already uses, so a field set up in one app reads the same in the other. Older
Planner versions ignore the key and keep it (unknown keys are kept on both platforms). Default
values are text, as Android stores them; Windows turns them into its input values. People come from
Notion's user list (`GET /v1/users`) and relation choices from the related database's pages, both on
`api.notion.com`, so no new host. The last project used for a new timer is device-only
(`planner.lastTimeProject` in the app's storage, `last_time_project` in Android's device store,
never backed up). No new dependencies.

## 2026-11-28: Android: Planner instead of Time Tracker, without Firebase

The Android app is rebuilt as Planner (application ID `to.wim.planner`, Dev build
`to.wim.planner.debug` "Planner Dev"), from the same spec as Windows and the website.

- **Firebase removed.** Time Tracker used Firebase Cloud Messaging to show a timer started on the PC.
  Planner has no push: each device loads the time entries from Notion (every 60 seconds while open,
  every 30 minutes in the background), so the `google-services.json`, the Firebase plugin and the
  push permissions are gone and no data goes to Firebase. *Reversed on 2026-11-29: timer
  notifications through Firebase Cloud Messaging are back, see the entry of that date.*
- **Two languages.** Planner is written for nl-BE with an English translation, like the website, so
  `values-fr`, `-de`, `-es` and `-it` were dropped. The language is a synced setting (`lang`),
  applied by the app itself rather than by the phone's per-app language. *Reversed on 2026-11-29:
  six languages and System, see the entry of that date.*
- **Icon:** the chosen Planner icon (blue calendar, `icon/blauw/d-kalender-taart`) for the launcher
  layers and `ic_launcher-playstore.png` (512 x 512) for the store listing.
- **Rounding** of time entries follows Time Tracker and Windows: when the timer stops, the start
  and the end are each rounded to the nearest step of the project's rounding minutes (half up), the
  end at least one step after the start. (Corrected 2026-11-29: the first Android build kept the
  start and rounded the end up from it.)

## 2026-11-28: Android: notifications without WorkManager, widgets with Glance

- **Reminders** are alarms (`AlarmManager`), exact where the phone allows it. They are worked out
  from the cached data by plain code (`Reminders.kt`, unit tested), with the same `notify` field
  names as the web app (`events`, `taskPlanning`, `taskDeadline`, `lead`, `allDayTime`,
  `longRunningHours`), so both read the same synced settings.
- **Background refresh** is a periodic `JobScheduler` job (30 minutes, with a network) and a boot
  receiver, which needs no extra library. Its job id is far above the ids WorkManager hands out
  (WorkManager comes in with Glance and counts up from 0).
- **The running timer** was first an ongoing notification without a foreground service; from
  2026-11-29 to 2026-12-09 it was one, and since then it is a Live Update without one (see below).
- **Widgets use Jetpack Glance** (`androidx.glance:glance-appwidget` and `glance-material3` 1.2.0),
  Google's Compose-style library for home-screen widgets, maintained with the rest of AndroidX.
  Without it each of the five widgets would be hand-written RemoteViews layouts with their own list
  adapters. The running timer in a widget is a RemoteViews `Chronometer`, so it ticks without
  updates.
- **No Quick Settings tile and no app-icon shortcuts** (the owner dropped them from this release).
  Keyboard shortcuts and the tray are desktop features. *App-icon shortcuts came back on
  2026-12-05, see that entry.*

## 2026-11-28: Planner: one worker for sign-in, the API pass-through and the web version

This repository starts as a copy of Time Tracker and becomes Planner. The owner chose separate
native apps (Android: Kotlin, Compose, Material 3; Windows: Electron, React, Fluent) next to a web
version, over one shared web code base in all three.

- **Worker** (`worker/`, `https://planner.wim.to`): sign-in with Google (Calendar), Notion and
  ClickUp for all three versions through one OAuth client per service, the same signed-state and
  PKCE flow Time Tracker uses for Notion. It stores nothing. Time Tracker's settings sync and timer
  notifications are not part of it.
- **Web version** from the same worker (static assets in `web/public/`) instead of a separate
  Cloudflare Pages site: one address, one deploy, and same-origin calls, so the API pass-through
  needs no CORS and refuses other websites. Cloudflare recommends Workers static assets for new
  projects.
- **Pass-through** `/api/notion/*` and `/api/clickup/*` for the web version only, because Notion's
  API refuses calls from web pages. The native apps call the APIs directly.
- **Google scopes** kept to the calendar list (read only) and events; the app stays unverified
  ("In production", at most 100 users) until other people use it.

## 2026-11-24: Status bar icon keeps Material's 2dp padding

The status bar and lock screen icon (`ic_notification.xml`) drew the dial edge to edge on its
24dp canvas. Its outermost pixels were cut off at the canvas border, so the circle looked
slightly flattened on the lock screen. The dial is now 20dp wide with 2dp padding on every side,
the live area Material uses for status bar icons. Shape and cut-out hand are unchanged.

## 2026-11-22: Icons: same padding in every app, white background, white details; colour scheme follows the icon

_Replaced on 2026-12-04: the shared DESIGN.md was removed; see that entry. Kept for history, not as a rule._

Part of the owner's icon roll-out to all apps. Time Tracker goes back to its previous icon (the
dial from before #169): a circle in orange → red → magenta with a white elapsed-time slice (35%
opaque), a white hand and a white pivot. The stopwatch with a fading slice and its soft red plate
are gone again.

- **Padding:** the launcher foreground and themed layers sit in one group (pivot 54,54, scale
  0.9724) so the dial's furthest point is 26.3 units from the middle of the 108 canvas. The
  generator (`windows/scripts/generate-icons.cjs`) writes the group; the launcher shortcut bitmap
  (`ShortcutHelper`) applies the same scale.
- **Backgrounds:** the adaptive-icon background is plain white (it already was before #169); the
  shortcuts are on white. Windows has no background: the bare dial, same tight fit as before.
- **Details:** the slice, hand and pivot stay `#FAFAFA` (slice at 35%) as in the old icon; the
  themed layer keeps the hand cut out.
- **Status bar icon:** the dial silhouette (the themed layer's shape, hand cut out), tight on the
  24dp canvas without padding, so it follows the app shape.
- **Colour scheme:** the Android fallback palette is already seeded from `#F04438`, the middle
  stop, so nothing changed. On Windows the accent follows the system's accent colour, as before.
- The `ShortcutIconColor` plate and slice helpers from #169 are removed with the plate.

## 2026-11-22: New icon: a stopwatch with a fading slice

_Replaced on 2026-12-04: the shared DESIGN.md was removed; see that entry. Kept for history, not as a rule._

Part of the owner's icon family for all apps: one meaningful shape with one gradient, on a soft
plate tinted with the app colour on Android (`#FEECEB` → `#FCDAD7`, never white) and with no
tile on Windows. The round dial became a stopwatch (crown and side button), and the hand and
pivot gave way to the elapsed time: a slice from 12 o'clock to the hand in the plate's colour,
fading from transparent to solid (owner's choice from three mockups, round 21, with the fade as
the owner's own addition). Android draws the fade with a sweep gradient; the reference
`icon.svg` approximates it with a linear one. The status bar icon is now the generated themed
stopwatch instead of Material's clock, and the launcher shortcuts draw the same stopwatch in the
workspace colour on a plate of that colour (`ShortcutIconColor.plateArgb`).

## 2026-11-13: Recent entries say when they couldn't load; readable tertiary text on Windows

From an antislop accessibility pass, run against the Windows app in a browser.

- **A failed load of recent entries now says so, with Retry, on both apps.** Before, a failed
  query was ignored and the section disappeared, as if there were no entries. The message shows
  only when a query failed and nothing is left to show; entries from a workspace that did load are
  shown as before (`RecentEntriesLoad` on Android, `recentEntriesFailed` in the Windows store).
- **Windows: light theme tertiary text from 0.446 to 0.58 black.** Fluent's value is 3.2:1 on the
  app background, under WCAG AA's 4.5:1, and it is used for small text (headings, hints, entry
  times). Dark mode's was already 5.7:1.
- **Windows: icon buttons are at least 28 px and named.** Refresh and Settings were 20 px (WCAG 2.2
  asks for 24), and the Settings back arrow was read out as "left arrow"; it is now "Back".
- **Start and Stop labels reach 4.5:1 on both apps.** A workspace colour behind white text was
  only darkened to 3:1 (the bar for icons and edges), so "Start" could be hard to read on a light
  workspace colour. The fill now aims at 4.5:1 for text (`WorkspaceFill` on Android,
  `getWorkspaceSolidFillColor` on Windows, same maths, both tested). The default green is darker
  (Android `#188038`; Windows `emerald-700`), and on Windows hover and press darken instead of
  lighten, so the label never drops under 4.5:1 while the pointer is on it.
- **Kept:** Windows buttons keep the arrow cursor, as native Windows (Fluent) buttons do.

## 2026-11-01: Claude Code sessions don't build the APK before pushing

Sessions ran `./gradlew testDebugUnitTest lintDebug assembleDebug` before every push, and CI then
runs the same and more. The APK built in the session was never used: the owner installs the one
from CI. Sessions now run only the unit tests and lint, which catch nearly every problem and
compile the app's code and resources. CI still builds the debug and release APKs, so a packaging
problem still turns the pull request red. Rejected: no local checks at all (every test or lint
failure would then cost a CI round trip).

## 2026-10-31: Settings sync through the worker instead of a Notion page

The owner asked to sync settings through the worker instead of the JSON code block on a Notion
page. Setting up the page took several steps on every device (create, pick a parent page, load
it elsewhere), and the page had to be shared with the app. Now sync is a switch, on by default,
and works as soon as you are signed in. The worker keeps one copy per Notion workspace and user
(it asks Notion `/users/me` who the token belongs to), in a SQLite-backed Durable Object per user:
nothing to set up in Cloudflare, and two devices writing at once can't overwrite each other's
check. Same payload and last-writer-wins rule as before; the server refuses a push older than
its copy and returns that copy. **Delete synced settings** removes it. `PRIVACY.md` lists what is
stored (owner approved storing settings on the server).

- **The old sync page is ignored** (owner's choice): the first device to sync uploads its own
  settings; a new install with no settings never uploads.
- **Rejected:** Cloudflare KV (needs a namespace created by hand and is only eventually
  consistent); keeping the Notion page as an option (two ways to sync); storing per device
  instead of per user (the point is sharing between devices).

## 2026-10-31: Sign in with Notion instead of an API key

The owner asked for Notion's sign-in (OAuth) instead of pasting an internal-integration API key.
Notion's token exchange needs a client secret, which can't be kept safely inside a downloadable
app, so a small Cloudflare Worker (`worker/`, `https://timetracker.wim.to`) holds it and does
only the code swap and token renewal. Sign-in stores nothing; a signed `state` carries what it needs.
The apps prove they started the sign-in with a PKCE-style verifier (Notion's OAuth has no PKCE of
its own), so a caught link or code is useless to anyone else. Windows gets the code back on a
local `127.0.0.1` port (no protocol registration, nothing that clashes with the Dev build);
Android through an app link with a separate scheme for the Dev build. Pasting an API key was
removed (owner's choice): one way in, and the next step, settings sync through the worker, needs
a signed-in Notion user. Existing users sign in once; their settings stay.

- **New network address and server**, approved by the owner: `PRIVACY.md` lists it. The worker
  has no npm dependencies. Cloudflare deploys it straight from this repository (Workers Builds,
  connected in the Cloudflare dashboard by the owner), so GitHub holds no Cloudflare token; its
  tests run in CI ("Worker").
- **Rejected:** a custom URL protocol on Windows (registry changes, and the Dev build would fight
  the real app for it); storing state in Cloudflare KV (not needed with a signed state); keeping
  the API key as a fallback (two ways to sign in, and no user identity for sync).

## 2026-10-17: Drag handles, and a workspace is removed only after asking

_Replaced on 2026-12-04: the shared DESIGN.md was removed; see that entry. Kept for history, not as a rule._

A design review of the sibling apps found four ways to put a list in order. The shared rule in `DESIGN.md` ("Reordering") is now a drag handle at the end of each row (`ui/theme/Reorder.kt`), so on Android workspaces (Settings) and presets (Manage presets) are dragged instead of moved with up and down arrows; screen readers keep Move up and Move down. Manage presets lists presets as rows instead of a card each, with full 48dp buttons. Removing a workspace happened at once, with no way back, and took its presets along: it now asks first in both apps, and on Android it moved into the workspace's editor (Remove workspace at the bottom), as presets already did. The error banners on the timer use the shared banner shape (`AppShapes.Group`), the timer and editors keep a readable width on wide windows (`Layout.kt`), and "Dismiss" became "Close" as in the other apps. Windows keeps its up and down buttons: dragging is the Android pattern, and the Windows app follows Fluent. Rejected: Undo instead of a confirmation (the presets go with the workspace, and they are spread over several screens).

## 2026-10-17: Less help text

_Replaced on 2026-12-04: the shared DESIGN.md was removed; see that entry. Kept for history, not as a rule._

The owner found the app over-explanatory; the shared rule is in `DESIGN.md` ("Wording"): help text only says what the screen can't. Removed: the first-launch banner in Settings on both apps (the timer screen now says what to set up and leads there). Shortened: the sync "not connected" line, the extra-fields hint and (Android) the Dynamic color line. Kept: consequences, privacy notes and setup steps. Rejected: removing every hint (the remaining ones say something the screen doesn't).

## 2026-10-16: Setup needed fills the timer screen

_Replaced on 2026-12-04: the shared DESIGN.md was removed; see that entry. Kept for history, not as a rule._

Without an API key or a workspace the timer screen showed a small banner above a timer that couldn't start. It was easy to miss, and Material 3 asks an empty screen to say what it means and offer the next step. Both apps now show one centred state instead of the timer: an icon, "Connect to Notion" (or "Add a workspace"), one sentence and an "Open settings" button. Noter for Notion uses the same words for the same setup. Android uses the shared `ui/theme/EmptyState.kt` (`DESIGN.md`, "Empty and setup states"); Windows keeps its Fluent look with the same layout. The choice of step lives in `setupStep.js` / `SetupStep.kt` with tests. Rejected: a larger banner above the timer (still a screen full of controls that do nothing) and opening Settings automatically on first start (surprising, and it hides what the app is for).

## 2026-10-16: Android: settings as one list, list rows for timers, full touch targets

A Material 3 audit (owner's request) of the Android app. Settings are one list with section
headers instead of collapsed cards (shared `SettingsKit.kt`); workspaces are list rows (tap to
edit). Active timers and recent time entries were a card each, which Material 3 lists as an
anti-pattern; they are now list rows, with the workspace colour as a dot. Their icon buttons were
shrunk to 36dp and the preset chips had their minimum touch size switched off, both below the
48dp that Android's accessibility rules require; both now keep the full size. The Windows app is
unchanged. Rejected: keeping workspace-tinted cards for recent entries (the dot carries the
colour without boxing every row).

## Android: keyboard room and Material 3 time picker (2026-10-15)

The app targets Android 15+ and draws edge to edge, so the system no longer shrinks the screen when the keyboard opens (`adjustResize` has no effect). Every Android screen with text fields now adds the keyboard to its content insets (`ScaffoldDefaults.contentWindowInsets.union(WindowInsets.ime)`), so the focused field scrolls into view. The time fields use the Compose Material 3 `TimePickerDialog` instead of `android.app.TimePickerDialog`, which drew in the old platform style with a teal-green accent. Rejected: opting out of edge-to-edge (not possible for apps targeting Android 15+) and theming the platform dialog (still the old look).

## Running timer description saves while typing (2026-10-15)

Both apps save a running timer's description 800 ms after the last keystroke, besides on Enter/Done, leaving the field and Stop. An emptied field waits for Enter/Done, Stop or (Windows) leaving the field, so the page does not get the date as title halfway through retyping. Android starts the description with a capital letter. Rejected: saving on every keystroke (a Notion request per letter).

## Android backup copies only the settings file (2026-10-15)

The Android backup rules used to back up everything except the API key files. They now list only the settings file (`notion_settings`), the same allow-list approach as the template and the sibling apps: a file added later is never backed up by accident, and `BackupRulesTest` fails if the rules drift or ever include the API key. What is backed up today is unchanged (the settings file is the only other file the app writes). Rejected: keeping the exclude list (one forgotten exclusion leaks a secret into the backup).

## Phone testing doesn't block merging (2026-10-15)

The owner can't review code and can't always test a pull request on the device right away, so pull requests waited for a manual test that adds little over CI. Green CI (unit tests, lint, builds) is now enough to merge; the owner tests afterwards with the steps from the pull request and always before a release, and problems are fixed in a new pull request. Merging to `main` does not reach users: releases stay manual. Rejected: keeping the phone test as a merge gate (pull requests pile up and go stale).

## Back to GitHub Releases instead of Google Play (2026-10-14)

The owner chose to publish through GitHub Releases again, as before the Google Play entry below. One GitHub Release with the `vX.Y.Z` tag again holds the Windows installer and the signed Android APK; the Play upload job, the AAB and the `PLAY_SERVICE_ACCOUNT_JSON` secret are no longer used. The Android signing key stays the one already in the GitHub secrets, so phones that installed a GitHub APK keep updating. Trade-off: the repository is public, so anyone can download the installer and the APK. Rejected: keeping Play internal testing for Android and run artifacts for Windows (manual downloads, no update notice, and a Play developer account to maintain).

## Shared design rules have their master copy in the template (2026-10-14)

_Replaced on 2026-12-04: the shared DESIGN.md was removed; see that entry. Kept for history, not as a rule._

`DESIGN.md` was kept identical in the three sibling apps by hand, with no single place to start a change, and the copies had drifted (Snoozer was missing the Loading section; the Tracker for Simkl icon row was out of date in two apps). The android-app template (`wimvdon/android-app`) now holds the master copy; each app keeps a full copy so Claude sessions can read the rules without opening another repository, and only its "This app" section is its own. Rejected: keeping the file only in the template (sessions in an app would have to fetch it every time) and a shared library for the design kit (a new dependency and more setup than three small apps need). The design kit files (`ui/theme/`) stay in the apps.

## Android through Google Play, no GitHub Releases (2026-10-14)

The repository becomes public (free GitHub Actions minutes), and the apps should not be freely downloadable. The Release workflow no longer creates a GitHub Release. The `vX.Y.Z` tag is still created (after a successful release), and the version rules (`android/scripts/release_version.py`) are unchanged. Same setup as the sibling apps Snoozer and Tracker for Simkl.

- **Android:** a signed AAB goes to Google Play's **internal testing** track; the owner installs from Play with automatic updates and no longer needs Obtainium. Uploaded with `r0adkll/upload-google-play` (approved by the owner), a widely used action, pinned to the v1.1.5 commit, in its own job with read-only GitHub access that runs only after both apps passed. The tag is created by a separate job afterwards, so a failed run leaves no tag and can be re-run. Rejected: a hand-written upload script against the Play Developer API.
- **Windows:** no public download at all (the owner's choice). A release's installer is a file of the workflow run (kept 90 days), downloaded by hand. Trade-off: no update notice and manual installs; once the repository is public, anyone signed in to GitHub can download run artifacts. Rejected: a GitHub Release with only the installer (public download); the Microsoft Store (a much larger change).
- **A new Google-generated app signing key** (Play App Signing), not the key shared with the owner's other apps; the existing key is only the upload key. Cost: the GitHub-installed Android app must be uninstalled once, losing the saved API key and settings (time entries are in Notion). Rejected: giving Google the shared key, which ties the three apps' signing together.
- **A build-only run (`none`) still produces a Dev installer, an APK and an AAB**, the AAB for the first upload by hand, with versionCode 1 so they can never update an installed app.
- Selling the apps later would need Google's billing library (a new dependency) and a way to sell the Windows app; not part of this change.

## All rights reserved, no open-source licence (2026-10-14)

The repository becomes public so GitHub Actions minutes are free, but the code is not meant to be reused: the apps may become paid later. `LICENSE` is therefore a plain copyright notice ("all rights reserved"): the source can be read, but not copied, modified, distributed or sold without written permission. Without any licence the default is the same under copyright law; the explicit notice makes it clear to readers. Rejected: MIT, Apache 2.0 and GPL, which would let anyone reuse the code or publish their own build. Note that by GitHub's terms of service, other GitHub users may still view and fork a public repository on GitHub itself; that grants no other rights.

## Aligned with the windows-electron-app and android-app templates (2026-10-14)

The repository now follows the rules and workflows of the private `wimvdon/windows-electron-app` and `wimvdon/android-app` templates, like the sibling apps Snoozer and Tracker for Simkl.

- **Rules and process:** `CLAUDE.md` for Claude Code sessions, a plain-language pull request template with PC and phone test steps, weekly Dependabot updates (npm in `windows/`, Gradle in `android/`, GitHub Actions), `PRIVACY.md`, `.editorconfig`.
- **CI** runs on pull requests *and* on pushes to `main` (as in the templates; previously pull requests only), cancels outdated runs, and the Android job now also runs **lint** (errors fail, no baseline) and the release-script tests, and attaches `TimeTracker-<version>-debug.apk` unzipped. Lint found 5 errors, fixed in code: Compose string lookups now use `LocalResources`, and the "timer stopped" broadcast names the app's own package, so other apps can no longer receive the Notion page ID it carries.
- **Release workflow** restructured like the templates: a *plan* job with tested version maths (`android/scripts/release_version.py`), the Android signing key checked before the build (`decode_keystore.py`, `VerifySigningKey.java`), tests and lint before the signed build, and a separate *publish* job, the only one with write access, that uses `gh release create` instead of a third-party action.
- **Android debug builds use `applicationIdSuffix = ".debug"` and the name "Time Tracker Dev"**, so a pull request's APK installs next to the released app with its own settings and API key, like the Windows Dev installer.
- **Node.js version in `windows/.nvmrc`** (24), used by CI and development.
- **`sandbox: true`** is set explicitly on the window (the Electron default), as in the template, so it can't be switched off by accident.
- **Android sources moved from `src/*/java/` to `src/*/kotlin/`**, the template's layout.
- **Kept on purpose, unlike the templates:** the Windows app stays JavaScript with Tailwind and Fluent icons rather than TypeScript, Fluent UI components and electron-vite, and has no Playwright end-to-end tests; moving would be a rewrite of a released app, and the installer smoke test already starts the real packaged app on Windows. Android `minSdk` stays 26 (Android 8.0) instead of 31 so existing users keep getting updates. Six languages instead of two.

## No backend: clients call Notion directly

Each user creates their own Notion internal connection and pastes the token into the app.

- **Why:**
  - There is no server to host, secure or pay for.
  - Data never passes through a third party.
  - An internal connection needs no OAuth app review.
- **Trade-offs:**
  - Setup is manual: create the connection, then share the page with it.
  - Every device holds the token.
  - Rate limits (about 3 requests/s per integration) are shared by all of a user's devices.

## Notion as shared state, not just storage

A timer is "running" because its Notion page has the *running* status. There is no separate running-timer record. That makes cross-device behaviour fall out naturally:
- A timer started on the phone shows up under **Active timers** on the PC and can be adopted there.
- Stopping on either device is detected by the other within a minute.

The cost is the 60-second polling loop. Notion has no push or webhook channel for internal integrations that a desktop or phone client could receive.

## Settings sync through a JSON code block

*Replaced on 2026-10-31 by sync through the worker (see that entry). Kept for the history.*

The settings (workspaces, presets, preferences) are a single JSON document in a code block on a user-chosen page.

- **Discarded alternative:** a Notion database with one row per setting or workspace. It would need a schema, many requests per sync and conflict handling per row. A code block is one read and one write.
- **Page creation:** Notion rejects `parent.workspace` for internal integrations, so the sync page is created inside an existing page the user picks.
- **Size limit:** the JSON is chunked into 2000-character `rich_text` segments because of Notion's per-segment limit.
- **Conflict resolution:** whole-payload last-writer-wins by `updatedAt`. Simple and predictable; concurrent edits to different settings on two devices lose one side. This was accepted because settings change rarely.
- **Not synced:** the API key, so a leaked sync page never exposes credentials. Device-only settings (always on top, start with Windows, Android dynamic colour) aren't synced either.

## Two native-feeling apps instead of one cross-platform codebase

Windows uses Electron + React; Android uses Kotlin + Compose. Each app uses the platform feature that makes the timer usable:
- **Windows:** tray icon, Mica, always-on-top mini window, start with Windows.
- **Android:** foreground-service notification with Stop, launcher shortcuts, Material You.

The price is duplicated logic (Notion client, rounding, sync, preset rules). The code compensates by mirroring comments and rules across both apps, and by making each app read the other's sync variants (locale tags, preset value shapes).

## Rounding at stop, with a minimum duration

Entries are created with the exact start time. When stopping, both start and end are rounded to the nearest N minutes (5, 10 or 15; half rounds up), and the end is at least `start + N`.

- **Exact start while running:** the running entry, and the elapsed time shown, is truthful.
- **Rounding at stop:** the stored entry still matches what the user's existing Notion Start/Stop button formulas produced, which `rounding.js` replicates.
- **Minimum duration:** a quick start/stop still records one billing unit.

## Notion sign-in handling

*Since 2026-10-31 the apps store a Notion sign-in (access and refresh token) instead of an API key, in the same encrypted places; see the entry of that date. The notes below describe how the storage was chosen.*

### Windows

- The token is only used for requests in the Electron main process. The renderer receives it through `store:get` because the Settings screen shows the field, and reaches Notion only through named IPC channels.
- **At rest, the token is encrypted with Electron's `safeStorage`** (`electron/apiKey.cjs`), which on Windows uses DPAPI: only the same Windows user on the same PC can decrypt it, without extra native modules. A plain token saved by an older version is moved over on start-up. If the settings file is copied to another PC or user, the token can't be decrypted and must be entered again. If encryption is ever unavailable, the token falls back to the old plain field so the app keeps working.
  - *Replaced (2026-10-14):* earlier versions relied only on electron-store's `encryptionKey`, a key embedded in the source. That stays on for the rest of the file, but it is **obfuscation, not security**: anyone with the file and this repository can decode it.
  - *Downgrading* to an older version loses the saved token (that version can't read the encrypted field); enter it again.

### Android

- The token is in EncryptedSharedPreferences (AES-256-GCM, key in Android Keystore) and is excluded from cloud backup and device transfer.
- If the keystore is corrupted (known on some devices after restore), the app recreates the encrypted file, then falls back to plain private prefs so it keeps working instead of crashing. Users may have to re-enter the key.

## Rate limiting: retry and cache

Loading a workspace fires several calls at once: schema, related pages, users, and running and recent queries for every workspace. That easily exceeds Notion's rate limit.

- **Retry (both clients):** 429 and 5xx are retried with `Retry-After` or exponential backoff (up to 4 attempts).
- **Cache (Android):** `NotionRepository` caches schemas, related-database pages and users for 60 s and serves a stale copy when a refetch fails. Showing the last known schema beats showing fields without options.

## Never lose a running timer

Several deliberate choices protect against silently losing time:

- **Failed stop:** the local timer is kept and an error is shown. On Android the notification switches to a "stop failed" state so the user can retry. Previously an offline stop cleared the timer while the Notion entry ran on forever.
- **Failed running-timer query:** the active timer is not cleared (covered by `useStore.test.js`).
- **Just-stopped timers:** filtered out for 60 s because Notion's query can return them briefly. Otherwise they would be re-adopted.
- **Pending edits:** flushed before the stop request.
- **Deleted page:** detected and shown as a dialog, not a generic error.

## Android foreground service with `specialUse`

_Replaced on 2026-12-09: the timer is a Live Update without a foreground service._

A visible, live-updating notification with a working **Stop** button is the core Android feature. It has to work while the app is closed, and the service stops the entry in Notion itself. None of the predefined foreground service types fits a user-started work timer, so it uses `specialUse` with subtype `timer`.

## Data model evolution without schema versions

Stored shapes are migrated when read:
- `migratePropertyMap` and `migrateActiveTimer` on Windows;
- kotlinx.serialization with `ignoreUnknownKeys` and defaults on Android;
- `withPresetTitles` in both apps.

Older settings files, and sync payloads written by an older app on another device, load without a migration step. This was chosen over versioned migrations because the same data arrives from two apps that may be on different versions.

Android uses **kotlinx.serialization** for everything: stored settings and the sync payload as `@Serializable` classes (default values for missing fields), and Notion responses as `JsonElement` trees read through null-safe helpers. Notion request bodies keep their `null`s, because Notion reads an explicit `null` as "clear this field".

## Desktop details

- **Coloured tray icon:** tinted per pixel from a template PNG and re-encoded with a ~40-line PNG encoder in `main.cjs`, avoiding a native image dependency.
- **Single instance:** `requestSingleInstanceLock` plus `--preset=<id>` lets desktop shortcuts start a preset in the already-running app.
- **Installer:** one-click, per-user NSIS, so no admin rights are needed. App data is kept on uninstall so reinstalling preserves settings. The installer isn't code-signed, which means SmartScreen warns; a certificate costs money and the audience is small.
- **Language:** tray strings live in the main process, keyed by language subtag, because the renderer's i18n isn't available there.

## Electron security hardening (2026-10-14)

Following the Electron security checklist, beyond process isolation and the CSP:
- **`app://bundle/` instead of `file://`:** the UI is served by a custom protocol that only maps to files inside `dist/` (`electron/bundlePath.cjs`, unit tested against `../` tricks), so the page can't read other local files. This also allows the `grantFileProtocolExtraPrivileges` fuse to be off.
- **IPC sender checks:** every `handle()`/`on()` channel in `main.cjs` ignores or rejects messages that don't come from the app's own page.
- **Blocked permissions:** permission requests (camera, notifications, …) and `<webview>` are refused; the app uses none of them.
- **Electron fuses** (`package.json` → `build.electronFuses`): no `ELECTRON_RUN_AS_NODE`, `NODE_OPTIONS` or `--inspect`, cookie encryption on, and the app only loads from its integrity-checked `app.asar`.

## Packaging, lint and installer tests (2026-10-14)

- **Only main-process packages are runtime dependencies** (`electron-store`). React, Fluent icons and Zustand are bundled into `dist/` by Vite, so they are dev dependencies and no longer shipped a second time inside the app: the packaged app code went from 119 MB to 1.9 MB.
- **ESLint** with the recommended rules and the classic React hook rules (`rules-of-hooks`, `exhaustive-deps`). The newer React Compiler rules (`set-state-in-effect`, `refs`) are left off: they ask for rewrites of working effect code, which is riskier than the warnings are worth without a UI test suite. The UI is forbidden from importing Node.js or Electron.
- **Dev builds install next to the real app.** `npm run dist:dev` (`electron-builder.dev.cjs`) builds *Time Tracker Dev*, with its own app ID, Start menu entry and settings folder, so testing a pull request never touches the real settings, token or running timer.
- **The installer is tested on Windows in CI.** `windows/scripts/smoke-test-installer.ps1` installs it silently, starts the installed app (with the fuses on), checks its window, and uninstalls it, on every pull request and before every release.
- **Node.js 24**, the current LTS, in CI and for development. npm 11's `allowScripts` in `package.json` only lets esbuild run its install script.

## Releases from CI only

GitHub Actions builds both apps from a tag and publishes them together, so the Windows and Android versions always match.

- **Version:** derived from the tag; the Android version code is `major × 10000 + minor × 100 + patch`, so it always increases with semver.
- **Signing:** the key comes from environment variables, so no keystore file or password is ever in the repository.
- **Without secrets:** non-publishing runs fall back to a debug APK, so forks and PRs still produce artifacts.
- **Refusal rules (2026-10-14):** the workflow refuses to publish from outside `main`, when the tag or release already exists, when the version isn't higher than the previous release (Android would refuse the update), or when nothing changed since the previous release. A build-only run builds the Windows *Dev* app, so trying it never replaces the installed app.
- **Local builds:** the local `build.bat` scripts were removed in favour of Releases. A local APK has a different signature, which caused install conflicts with released builds.

## electron-store 8 and @vitejs/plugin-react 4 held back (2026-10-14)

Two Dependabot major updates were merged with red CI and reverted:

- **electron-store 11** is ESM-only (since 9). `electron/main.cjs` is CommonJS, so `require('electron-store')` returned a module object instead of the class and the installed app showed an error window at launch (caught by the installer smoke test). Moving up needs the main process to load it with `import()` or to become ESM.
- **@vitejs/plugin-react 6** requires Vite 8; the app uses Vite 6, so `npm ci` refused to install. Moving up needs Vite upgraded first (plugin-react 5.2 supports Vite 6 to 8).

Merge either update only when all three CI jobs, including the installer smoke test, are green.

## App name "Time Tracker" and app ID `to.wim.timetracker` (2026-11-06)

- **Name:** the installed apps are called *Time Tracker* everywhere (Start menu, window, installer, settings folder, sign-in pages); the Dev builds are *Time Tracker Dev*. Only store listings and the project itself use *Time Tracker for Notion*. Android was already called *Time Tracker*; Windows was *Time Tracker for Notion* up to v1.8.
- **App ID** on both platforms is `to.wim.timetracker` (the owner's domain, wim.to), replacing `com.impca201.notiontimetracker` (Android) and `com.wimvandonck.notiontimer` (Windows), before the Play Store release. Never change it again.
- **Android:** a new application ID is a new app to Android. Phones with v1.8 or older keep that app; it does not update. Install the new one, sign in with Notion again (settings come back through settings sync), then uninstall the old one.
- **Windows updates in place.** The installer keeps the old installer ID (`nsis.guid` in `package.json`, the value electron-builder derived from the old app ID; the Dev build keeps its own in `electron-builder.dev.cjs`), so it replaces the installed *Time Tracker for Notion* instead of installing a second app. The first start moves `%APPDATA%\Time Tracker for Notion` to `%APPDATA%\Time Tracker` (`electron/dataFolder.cjs`), so settings and the Notion sign-in carry over. Taskbar pins of the old app point to its old file and need pinning again. `electron/buildConfig.test.cjs` checks these values.
- **Not renamed:** the sign-in link schemes (`timetrackerfornotion://`, worker), the Android data file names and the electron-store key, because changing them would break sign-in or stored data for no visible gain.

## Sign-in server address `timetracker.wim.to` (2026-11-06)

The apps use `https://timetracker.wim.to` instead of `https://timetracker-signin.wim.to`; Notion's redirect URL is `https://timetracker.wim.to/callback`. The worker answers on both addresses (`worker/wrangler.toml`) and builds Notion's redirect URL from the address it is called on, so versions up to 1.8 keep signing in and syncing on the old address (Notion keeps both redirect URLs). Synced settings are stored per Notion user, not per address, so both reach the same data. Remove the old address once no device runs 1.8 or older.

## Timer notifications through Firebase Cloud Messaging (2026-11-06)

A timer started on Windows shows its notification on the phone (owner's request). Android has no other reliable way to wake an app in the background than a push message from Firebase Cloud Messaging (FCM), so:

- **New dependencies (owner approved):** `com.google.firebase:firebase-messaging` (through the Firebase BoM 35.1.0) and Google's `com.google.gms.google-services` Gradle plugin 4.5.0, both Google's official, widely used tools. Firebase pulls in an old AndroidX Fragment (1.1) that lint rejects for `registerForActivityResult`, so `app/build.gradle.kts` requires Fragment 1.9.1 (a version constraint, not a new library). No analytics or Crashlytics: `firebase_analytics_collection_deactivated` is set, and FCM auto-init is off, so no push token exists before the app asks for one.
- **New network access (owner approved):** the phone talks to Firebase; the worker to `oauth2.googleapis.com` and `fcm.googleapis.com`. Firebase adds the Android permissions network state, wake lock and `c2dm.permission.RECEIVE` (listed in `PRIVACY.md`).
- **`android/app/google-services.json` is committed.** It names the Firebase project and holds a client API key that Google designs to ship inside the app: it only identifies the project and is not a secret. It has both the released and the Dev app.
- **The worker sends the messages** with the FCM HTTP v1 API, signing a JWT with the service account key in the Cloudflare secret `FCM_SERVICE_ACCOUNT` (WebCrypto, no library). It stores only each phone's push token per Notion user (at most 10, in the same Durable Object as the synced settings, owner approved), never the timer. Without the secret it sends nothing and answers normally.
- **Tied to settings sync, no extra switch:** with sync off, Windows sends nothing and the phone unregisters, so nothing about timers reaches the server. Deleting the synced settings also removes the phones.
- **The phone never replaces its own timer** with one from elsewhere, and removing a notification for a timer stopped on Windows writes nothing to Notion.
- **Only Windows → Android.** Windows has no push channel; it already notices a timer stopped on the phone with its 60-second refresh.

## Planner: settings sync through the worker, ClickUp planning kept by Planner (2026-11-28)

Settings are the same on every device (a basic function, not a later extra). The worker keeps one
settings document and one planning document (ClickUp task times and which tasks belong to which
meeting) per Google account in Workers KV
(`/sync/…`, `worker/src/sync.js`); an app proves who it is with its Google access token, which the
worker checks with Google (and that it was issued to Planner's own client). Considered: Google
Drive's hidden app folder (needs an extra Google permission and consent text), per-device settings
(rejected by the owner). ClickUp planning is never written to ClickUp (neither start date nor a
custom field): it lives only in Planner's synced document. Likewise a task added to a meeting with
guests is linked in that document, never in the meeting itself, so private tasks never reach the
guests and a loose task at the same time as a meeting stays a loose task. Full product contract:
`docs/planner-spec.md`.

## Planner: calendar sync runs on the worker (2026-11-28)

The owner's Apps Script "Calendar Sync" (copy events from source calendars into a destination
calendar, with masking, buffers and orphan cleanup) moved into Planner: settings in the synced
settings (`calsync`, same field names), the copying on the worker (`worker/src/calsync.js`, cron
every 15 minutes), so it runs without any app open. For that the worker keeps, only for accounts
that turn automatic sync on, the Google refresh token, encrypted with a key derived from
`STATE_SECRET`; turning it off deletes it. Copies keep the Apps Script's label
(`<SYNC_TAG> <iCalUID>` in the description), so existing copies are taken over. Each run is limited
to a budget of Google calls (the Workers Free plan allows 50 per run; `CALSYNC_BUDGET`), and is
idempotent, so a large first sync simply continues on the next run; leftovers are only removed after
a run that read every source completely. "Kopieën wissen" deletes only the sync's own copies (the
Apps Script deleted every event in the destination). Considered: keeping the Apps Script (a second
place to maintain, settings not in Planner).

## Planner: one React UI for Windows and the website (2026-11-28)

The Windows app and the website share one React UI (`windows/src/`), built twice by Vite: the
default mode for Electron and `--mode web` into `web/dist`, which the worker serves. The UI reaches
the system only through `src/platform/` (Electron: `window.plannerAPI`; web: `platform/web.js`), so
the screens, the store and the logic are the same code. The website's CSP allows only
`www.googleapis.com` besides its own origin: Google Calendar accepts browser calls, Notion and
ClickUp go through the worker's pass-through. The Electron CSP stays `connect-src 'self'`; all
network calls go through the main process (`electron/apiRequest.cjs`, a fixed host per service).
Considered: a separate web app (two UIs to keep the same).

## Planner: only Dutch (nl-BE) and English (en-GB) (2026-11-28)

*Reversed on 2026-11-29: French, German, Spanish, Italian and System were added, see the entry of that date.*

Planner ships in nl-BE (the default) and en-GB. Time Tracker's French, German, Spanish and Italian
were not carried over: every text is new, and the owner uses Dutch. `src/i18n.test.js` checks that
both files have the same keys and placeholders, that every key the code uses exists, and that no
text has an em dash.

## Planner: what Time Tracker's Windows app parts were dropped (2026-11-28)

The Windows app no longer has Time Tracker's small always-on-top timer window, presets, the
`--preset=` argument, timer notifications to phones (Firebase) or the old settings sync per Notion
user. Timers keep working with Time Tracker's rules (same Notion properties), so both apps adopt
each other's running timer; the tray shows the running timer and can stop it. Closing the window
keeps Planner in the tray; **Start bij aanmelden** starts it hidden (`--hidden`). *The mini timer
was reversed on 2026-11-29 (owner's request), see the entry of that date; timer notifications to
phones came back the same day.*

## Planner: automatic updates on Windows (2026-11-28)

The owner asked for automatic updates. The installed Windows app uses **electron-updater** (part of
electron-builder, which the app already uses; widely used and maintained) with the GitHub provider:
it reads the public releases of `wimvdon/planner` on github.com and downloads the installer from
GitHub's release storage (`objects.githubusercontent.com` / `release-assets.githubusercontent.com`).
It checks 30 seconds after start and every 6 hours, downloads in the background, shows "Versie x is
klaar" with **Herstarten**, and otherwise installs when Planner quits. The Dev build and `npm run dev`
never check (`electron/updater.cjs`). The release attaches `latest.yml` and the `.blockmap`; the
installer is named `Planner-Setup-x.y.z.exe` without spaces, because GitHub renames assets with
spaces and `latest.yml` would point to a file that is not there. The website needs nothing: it is
always the newest version. Android still updates by installing the new APK.

## Planner: calendar sync settings keep the Apps Script field names (2026-11-28)

The calendar sync settings in the synced `calsync` key keep the owner's Apps Script names in
capitals (`DESTINATION_CALENDAR_ID`, `SYNC_DAYS`, `SYNC_TAG`, `SOURCES`), unlike the rest of the
settings, so the worker's port reads them unchanged and existing copies keep their label. A new
destination adopts a label (`Sync-NNNNN:`) already found in its copies instead of making a second
set. The section is hidden on screens of 599 px and narrower: it is a desk task with many fields.

## Planner: Cloudflare Web Analytics on the website (2026-11-28)

Cloudflare adds its Web Analytics script to planner.wim.to (a setting of the wim.to zone, not of
this repository). The owner chose to keep it. It counts page views without cookies; the privacy
policy says so. The Windows and Android apps have no analytics.

## Planner: the server keeps the Notion and ClickUp sign-ins (2026-11-28)

The owner asked that connections survive signing in on another browser or device ("alle koppelingen
moeten behouden blijven"). Until now every browser, PC and phone kept its own Notion and ClickUp
sign-in, so a new browser had to connect both again. Google stays the identity and is signed in on
each device; the Notion and ClickUp sign-ins now follow the Google account: the server keeps them
per Google account (`worker/src/tokens.js`, `/tokens`) and hands the access token to every device
signed in with that account.

The trade-off: the server now holds tokens that open the user's Notion and ClickUp. Someone who got
both the KV data and the `STATE_SECRET` could read them. Mitigations: every entry is sealed with
AES-GCM (its own key label, separate from the calendar sync's), the refresh tokens never leave the
server (devices only get short-lived access tokens; only the server renews, which Notion's rotating
refresh tokens need anyway), only a valid Planner Google token for the same account can read an
entry, and **Loskoppelen** on any device deletes it from the server. A device that had a sign-in
from before uploads it once, so nobody has to connect again.

## Planner: visual pass on the website and the Windows app (2026-11-28)

Every screen was walked with realistic test data (a full week of events, slots, Notion and ClickUp
tasks, time entries, a running timer, offline and not-connected states) in light and dark, from the
360 px minimum window to a wide desktop. Changes:

- Below 900 px the view switch is a menu and the header shows only the Planner mark, so the header
  no longer runs off the window between 600 and 900 px (the page scrolled sideways there).
- Calendar blocks: in narrow columns the end time moves to its own line instead of being cut off,
  the kind icon disappears first, and short events keep title and time on one line. The day totals
  in the column header hide when the column is too narrow to show them on one line.
- A calendar that can't be loaded now says so above the grid, with **Opnieuw proberen**; before,
  the grid just stayed empty.
- In Taken, a source whose service isn't connected shows one neutral line per service with
  **Verbinden** (opens Settings) instead of a red error per source.
- Panel footers keep their actions on one row: Delete is an icon button at the far end; in a task,
  **Starten** comes before the link to Notion or ClickUp.
- Segmented controls in panels are as wide as their options (they looked like an empty extra
  option), search marks a slot as **Tijdslot**, and the first onboarding step has its buttons in the
  same place as the other steps.

## Planner Android: dates in nl-BE and en-GB (2026-11-28)

The Android app set its language as a bare `nl` or `en`. Without a region, Android's date picker
started its weeks on Sunday and formatted dates the American way in English. The app now uses
`nl-BE` and `en-GB`, as Windows and the website already do, and the date picker also takes the
first day of the week from Planner's own setting.

## Planner: timer notifications through Firebase Cloud Messaging (2026-11-29)

Wim asked for "absolute feature parity with Time Tracker", which includes Time Tracker's timer
notification pushed to the phone: a timer started on the PC shows on the phone within seconds,
also with the app closed, instead of at the phone's next refresh (up to 30 minutes in the
background). Android has no other reliable way to wake an app in the background than a Firebase
Cloud Messaging (FCM) push, so this reverses "without Firebase" of 2026-11-28. Approved by the
owner by asking for it; `CLAUDE.md` now allows FCM for timer notifications only.

- **New dependencies:** `com.google.firebase:firebase-messaging` (through the Firebase BoM 35.2.0)
  and Google's `com.google.gms.google-services` Gradle plugin 4.6.0, Google's official and widely
  used tools (Time Tracker used 35.1.0 / 4.5.0; lint asked for the newer ones). Firebase pulls in an
  old AndroidX Fragment (1.1) that lint rejects for `registerForActivityResult`, so
  `app/build.gradle.kts` requires Fragment 1.9.1 (a version constraint, not a new library). Only
  Cloud Messaging: no Analytics, Crashlytics or other Firebase product;
  `firebase_analytics_collection_deactivated` is set, and FCM auto-init is off, so no push token
  exists before the app asks for one. Messaging 26 marks the token API (`getToken`, `onNewToken`)
  deprecated in favour of installation-ID registration; the token API still works and is what the
  worker sends to, so it is kept (the build shows three deprecation warnings). Moving to
  installation IDs needs the phone and the worker to change together.
- **New Firebase project `planner-wim`** with the Android apps `to.wim.planner` and
  `to.wim.planner.debug` (Planner Dev), not Time Tracker's project: Planner keeps its own key and
  can be set up or removed on its own.
- **`android/app/google-services.json` is committed.** It names the Firebase project and holds a
  client API key that Google designs to ship inside the app: it only identifies the project and is
  not a secret. It lists both apps.
- **New network access:** the phone talks to Firebase; the worker to `fcm.googleapis.com` and to
  `oauth2.googleapis.com/token` (it already used `oauth2.googleapis.com` for tokeninfo). Firebase
  adds the Android permission `com.google.android.c2dm.permission.RECEIVE` and also asks for network
  state and wake lock, which the widgets' WorkManager already had (listed in `PRIVACY.md`).
- **The worker sends the messages** (`worker/src/push.js`, `fcm.js`, taken over from Time Tracker)
  with the FCM HTTP v1 API, signing a JWT with the service account key in the Cloudflare secret
  `FCM_SERVICE_ACCOUNT` (WebCrypto, no library). Identity is the Google account, like `/sync`; it
  stores only each phone's push token per Google account (at most 10, KV key `dev:<sub>`), never the
  timer. Without the secret it sends nothing and answers normally. One message costs at most 12
  outgoing calls (tokeninfo, a Google token exchange, both cached, and one per phone), within the
  50 of the Workers Free plan. Messages go at high priority with 10 minutes to live.
- **Tied to the Google sign-in (settings sync), no extra switch:** Planner's settings sync is always
  on while signed in with Google, so that is the condition on both sides. Signing out of Google on
  the phone removes its token from the server and from Firebase first.
- **Windows and the website send only their own actions** (start, edit of a running timer, stop,
  discard), not what a refresh brings in, so two open devices don't echo each other. Time Tracker
  sent on every change of the active timer, which Planner doesn't keep. The entry stopped last is
  named in the next start (`previousEntryId`), as in Time Tracker, because messages can arrive out of
  order.
- **The phone never replaces its own timer** with one from elsewhere, a stop only ends the entry
  it names, and nothing is written to Notion for a pushed timer: it only changes the loaded entries
  until the next refresh reads Notion. The timer is shown as a plain ongoing notification (a Live
  Update from Android 16, see 2026-12-09), which Android allows from the background.
- **R8:** Firebase brings its own keep rules; the release build was checked (the service, Firebase's
  component registrars and its init provider survive minification), so `proguard-rules.pro` needs
  nothing new.
- **Only Windows and the website → Android.** The PC and the website have no push channel; they see
  a phone's timer at their 60-second refresh.

## Planner Android: widgets show the coming days, and the phone's calendars (2026-11-29)

The widgets and the reminders used whatever range the app had last loaded. With the app on the
day view the Planning widget showed only today; after browsing to next week, "Agenda en taken"
showed nothing for today. The repository now keeps today and the next 14 days apart from the
visible range (in the offline copy), renews them with the background refresh and, while the app
is open, at most every 10 minutes; widgets and reminders use the app's list inside its range and
those days outside it.

Wim asked to use the phone's own calendar storage without any risk of conflicts with Google. Planner
reads the Calendar Provider (`READ_CALENDAR`, asked only when "Calendars on this phone" is turned
on) and never writes to it. Calendars Google already gives are skipped (matched by Google calendar
id), events in both places are shown once (iCalendar UID and start), and the rest is read only.
No new dependency. Phone calendar ids are a hash of account and name, so they stay the same across
restarts and the normal per-calendar settings (on, colour) work for them.

## Planner: six languages and System (2026-11-29)

Wim asked for "absolute feature parity with Time Tracker", which has French, German, Spanish and
Italian next to Dutch and English, and a "System" choice. This reverses "only Dutch and English"
of 2026-11-28.

- **The synced `lang` setting** can now be `system`, `nl`, `en`, `fr`, `de`, `es` or `it` (the
  default stays `nl`). Any other tag maps by its language subtag (`de-AT` reads as `de`), an
  unknown one as Dutch, the same on every platform (`windows/src/lib/language.js`,
  `AppLanguage.kt`). An older app that gets a new value shows Dutch until it is updated.
- **System** follows the language of Windows, the browser or the phone, and English when Planner
  doesn't have it, as Time Tracker does. On Android it also follows the per-app language that
  Android's settings choose for Planner (`res/xml/locales_config.xml`, Android 13 and later);
  Planner's own choice wins when it isn't System. Because System is a synced value, each device
  resolves it to its own language.
- **Dates** use the language with a European region: nl-BE, en-GB, fr-FR, de-DE, es-ES, it-IT.
- **Texts:** every Planner string is translated in `windows/src/locales/{fr,de,es,it}.js` and
  `values-{fr,de,es,it}/strings.xml`, in Time Tracker's wording where the meaning is the same
  ("vous" in French, informal in the others, as `DESIGN.md` says). The tray menu and the sign-in
  page of the Windows app have them too. `src/i18n.test.js` checks that every language file has
  exactly the same keys and placeholders; Android lint checks every string is translated.
- **The picker** is a dropdown on Android (seven options don't fit segmented buttons), with each
  language named in itself.

## Planner: Toggl Track as a read-only time source (2026-11-29)

Wim asked to add "read-only Toggl Track time registrations (via API key)" as an alternative in a
project's time tracking settings, with a scope of user + workspace, client or project, and a link
to edit in Toggl.

- **New host:** `api.track.toggl.com` (Toggl Track API v9), GET only, on every platform. Windows
  and Android call it directly; the website goes through the worker's `/api/toggl/`, which refuses
  anything but GET. No new dependency.
- **The key** is Toggl's personal API token. It is kept like the Notion and ClickUp sign-ins: one
  per Google account, sealed (AES-GCM) on the worker under `tk:<sub>:toggl`, handed to each device,
  stored there like the other sign-ins (Windows `safeStorage`, Android encrypted preferences, web
  localStorage), never in the synced settings. One key for all projects (a key per project would
  need a second storage scheme for a rare case; a project's scope picks the workspace, client or
  project instead). Before it is kept, Toggl's `GET me` checks it.
- **Settings format:** `project.toggl` (spec section 3), never together with `time`; older apps
  keep the key unchanged and show no Toggl entries.
- **Throttle:** Toggl's free plan allows about 30 API calls an hour, so all Toggl projects share
  one `me/time_entries` call per load, the same range is loaded at most every 5 minutes, and never
  twice within 60 s (Vernieuwen included). A 402/429 keeps what is shown and says so.
- **Read only:** Toggl entries never become timers (no Stop, edit, delete, Recent, notifications,
  push or widgets); the panel's **Bewerken in Toggl** opens `https://track.toggl.com/timer`,
  because Toggl has no link to a single entry.

## 2026-11-29: Timer notification as a foreground service (Android)

_Replaced on 2026-12-09 by the Live Update without a foreground service (below)._

- **Why:** Wim asked for the same timer notification as Time Tracker. Android only colours the whole
  notification (`setColorized`) for a foreground service, and a service is what redraws the
  00:12:34 line every second. Wim approved the two permissions on 2026-11-29.
- **How:** `notify/TimerService.kt`, type `specialUse` (no predefined type fits a work timer, as in
  Time Tracker), permissions `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_SPECIAL_USE`
  (`PRIVACY.md`). It runs only while a timer runs, does no network work itself (Stop still goes
  through the existing receiver) and stops when the timer stops.
- **Fallback:** when Android refuses to start it (Android 12+ from the background, for example a
  pushed timer without a high-priority exemption), the same notification is posted plainly, with
  Android's clock in the header.

## 2026-11-29: "Planning" view and a fold-out month instead of the date picker

- **Why:** Wim asked for a schedule view and a month that folds out under the title, both like
  Google Calendar.
- **How:** the synced settings field `view` gains the value `schedule`. Older app versions don't
  know it and fall back to their default (Week), so the document format itself is unchanged. The
  fold-out month replaces the date picker dialog on Android and adds the same on Windows and the
  website (the title there did nothing). Its open state is per window and not saved.

## 2026-11-30: Shared calendars are added to the Google calendar list

- **Why:** Wim asked for calendars that others shared with him. Google's calendar list already
  holds the shared calendars he accepted, with his role on each, so Planner shows all of them and
  follows the role (owner/writer editable, reader and free/busy read only).
- **How:** a calendar that is shared but not yet in the list is added with `calendarList.insert`,
  so it also shows in Google Calendar on every device, rather than keeping a list of extra
  calendars in the synced settings (that would change their format and leave Google Calendar
  without it). This needs the scope `calendar.calendarlist` instead of
  `calendar.calendarlist.readonly`; it is changed together with the Google Tasks scope, so Wim adds
  the scopes in Google Cloud and signs in again once.

## 2026-11-30: Offline writes through a queue at the request door

- **Why:** Wim asked that the Windows app and the Android app work offline as far as possible. The
  apps already opened from a copy of the last load (Android fully, Windows without events and time
  entries); a write without a connection failed and was undone.
- **How:** one queue (outbox) per device at the request door, not per screen action: every write
  to an item (create, change, delete of events, Google tasks, Notion pages, ClickUp tasks) that
  gets no answer is kept with its request and replayed later in order. This covers every flow
  (planning, slots, timers, task edits) with one tested module per platform
  (`windows/src/lib/outbox.js`, `android/…/data/model/Outbox.kt`) instead of offline code in each
  action. New items get a temporary id that is replaced once they exist; a new Google event gets
  its id from the app, so a resend can never make it twice.
- **Conflicts:** last change wins per item, by time: before a waiting change is sent the item is
  read; when it was changed elsewhere after the change here, the change here is dropped and the
  user is told. Only the changed fields are sent, so unrelated fields changed elsewhere stay.
  Field-by-field merging would need the old value of every field on every platform; a change to
  the same item on two devices while one is offline is rare, and the message says what happened.
- **Not offline:** edits of "this and following" or all events of a series and adding a calendar
  by address need a read from Google first; they still say "no connection".
- **Device data:** the queue holds the same kind of data as the offline copy and stays on the
  device (Android: its own no-backup file, never in Android's backup). No new permission: online
  or offline is read from the answers, not from Android's network state.

## 2026-12-03: Keep the weeks loaded before

- Wim found the phone loading "everything on the spot all the time". Each load still asks for the
  month(s) around what is shown, but what was loaded before now stays next to it, up to 120 days,
  and the weeks two further either way load as soon as the shown days come within a week of the
  edge. Same rules on Windows and the website (`lib/loadedSpan.js`) and Android (`LoadedSpan`).
- Start, sign-in, Vernieuwen and a change of calendars or projects keep only the new window, so
  stale weeks never linger after those. An old running timer never stays from before: it always
  comes from the new load.
- No new data is stored: the app's own cache file (Android) and offline copy (Windows) hold the
  longer stretch, nothing on the server.

## 2026-12-02: Android feedback round (four screen recordings)

- **Tasks on any event:** a task dropped on any timed event that is not a slot is linked to it in
  the `planning` document, as meetings already were. The document format stays the same (a link
  is `{ cal, ev, o? }` whatever the event), so older app versions still read it; they only draw
  the task as linked when the event has guests.
- **Own filters for Taken and Tijd, on the device only:** the menu's project checkboxes (the synced
  `hidden` flag) now filter only the calendar. Taken and Tijd each get a project filter that is not
  synced, so the synced settings format is untouched and each device can show its own lists.
- **Taken and Tijd get their own "new" buttons:** Wim asked for an add-task button in Taken and a
  start-timer button in Tijd; this is an exception to "one + for everything new" (2026-11-29). Both
  open the same forms as "+".
- **Grid swipe (Android) without a pager:** the day, 3-day and week grid draws the days before and
  after the shown ones and moves them with the finger (an `Animatable` offset settled with a spring),
  instead of a `HorizontalPager`, so the hour column stays fixed and the vertical scroll position is
  shared by all days. No new dependency.
- **Planning scrolls on:** the list grows by four weeks near its end, up to two years ahead (Android)
  or 364 days (Windows/web), instead of paging by four weeks.

## 2026-12-03: Emulator tests with a debug-only demo mode (Android)

The 1.3.1 and 1.3.2 swipe fixes passed every unit test and still failed on the phone; a real
emulator reproduced the bug at once. Android changes can now run on an emulator in CI (by hand only since the 2026-12-03 entry above)
(`.github/workflows/emulator.yml`, docs/testing.md). No new dependency: the flows are `adb` and
`uiautomator` from a shell script, with a small Python helper, instead of instrumented tests
(which need AndroidX Test and Compose test libraries). The data comes from a demo mode that exists
only in the debug build (src/debug, checked with `BuildConfig.DEBUG`, switched on by a file only
`run-as` can create) and never reaches the network, so no account or secret is needed in CI. The
results are also pushed to a branch `emulator-results/<branch>`, readable on GitHub, because
artifacts can't always be downloaded where the changes are made.

## 2026-12-03: Time slots from drops, each task's own length, and a block menu

Wim asked for a task dropped on or against a planned task of its project to snap into a time slot,
and for events to become time slots. Each task's own length is written on its line in the slot
description (`1. Title (45 min)`); Wim approved this change to a synced format, and older apps still
read the lines (the length is ignored). A slot's Google event gets the nearest of Google's 11 event
colours (weighted RGB distance), because Google can't store the project's own colour. The menu on a
block holds only actions that exist nowhere else, so each action keeps one place (the side panel
keeps Open, Delete and the timer). On Android the menu opens on a long-press let go without moving,
so long-press and move still drags. Converting moves the event with Google's move call; between
two Google accounts that can't, so the event is copied to the slot calendar and removed. The drop
bug came from the all-day row appearing when a drag started (it shifted the grid); dates now take
whole-day drops in their header instead. No new dependency.

## 2026-12-03: Google Contacts as guest suggestions

Wim asked for his Google Contacts when inviting guests. The guest field now also suggests your
contacts, "other contacts" and (Workspace accounts) the organisation's directory, read through the
People API. That API only answers at `people.googleapis.com` (not `www.googleapis.com`), so the
apps reach one more Google host: read only (`GET` on three paths, checked in
`windows/electron/apiRequest.cjs` and `lib/webSession.js`), with the Google sign-in, and added to
the website's `connect-src`. Three read-only scopes (`contacts.readonly`,
`contacts.other.readonly`, `directory.readonly`) were added to the Google sign-in; the People API
was enabled and the scopes added in Google Cloud on 2026-12-03. The list stays in memory on the
device (not in the offline copy, not on the server). A sign-in from before keeps working and
offers to sign in to Google again. The directory scope is harmless for a personal Gmail account
(Google refuses that call, which is left out).

## 2026-12-04: Tijd filters on the linked task, relation filters, deadline time

Wim asked for Tijd's filter to offer the same Notion filters as Taken. A time entry page has no
status of its own (only the timer's), so Tijd now also filters on the status and properties of
the Notion task the entry is logged on. Tasks Taken already loaded are used as they are; the
others (mostly complete ones, which Taken doesn't load) are read once with `pages/{id}`, at most
60 a time, and kept in memory until a refresh. Relation properties became filters too: the value
is the related page's id, so filtering works before the titles are known, and the titles are read
from the pages themselves (one read per page, kept in memory). That is cheaper than querying every
related database and works for any relation. A Notion or ClickUp deadline can get a time (both
keep one); Google Tasks keeps a date only, so it gets none. The Android-only "Link" field on a new
task (written into the page body) confused Wim because no such property exists; it now only shows
for a link shared to Planner. No new dependency, no new host, no change to the synced documents.

## 2026-12-04: Google Tasks times through an unofficial Google access (test)

The Google Tasks API keeps only a task's day; Planner kept its own time next to it. Wim asked for
the real time in Google Tasks and, after hearing the risks (undocumented, against Google's terms,
a key to the whole Google account on the server, may stop at any time), chose to try it as an
option that stays off until connected. The route follows github.com/CU-Jon/HA-GTasks (Apache-2.0,
November 2026): the temporary `oauth_token` cookie from accounts.google.com/EmbeddedSetup is
exchanged once at `android.clients.google.com/auth` for an Android master token, which gives access
tokens as the Google Tasks app (`com.google.android.apps.tasks`), which reads
`tasks-pa.clients6.google.com` (`TasksApiService/Sync`). So the worker reaches two more Google hosts,
and stores one more kind of sign-in (`gtt:<googleSub>`, sealed like the others); Wim approved both
with this test. That sign-in endpoint refuses clients that offer ALPN, which `fetch()` always does,
so the worker writes the request by hand over a TLS socket (`cloudflare:sockets`) and falls back to
`fetch()` only when no socket opens; the error it returns says which way Google refused. The
connect step checks that the pasted account is the one Planner is signed in with (the list ids
must match the Tasks API's). First step: reading only, shown in Settings on desktop and web; using
the times in the calendar, writing them, and Android follow once the test shows it works. No new
dependency.

## 2026-12-04: Google Tasks times finished (read, write, Android)

The read test worked (Wim's extra Google account, times at 20:00 coming through). Wim: "Werk alles
af" and move it under the Google Tasks connection as an advanced option. Findings that shaped it:
the Tasks API names a task either by the sync id or its base64url form; a repeating task comes as
one task per future occurrence with its own id and a shared series id (`details[9]`), and the
repeat rule itself isn't in the data. So the apps match by id, else by title and day. Writing uses
the Google Tasks app's Sync write (as HA-GTasks' `build_schedule_mutation`) and reads the task back
to confirm; like HA-GTasks it never changes a repeating task's schedule, so a time changed on a
repeating task stays in Planner's `plans`. The connect check now uses the list ids of the app's
Google Tasks sources, so the sign-in can belong to an extra Google account.

## 2026-12-04: Repeating Google tasks from Google Tasks times

The Tasks API shows only 6 of Wim's 89 open Google tasks: it leaves most repeating tasks out. With
Google Tasks times connected, the apps add them from the server's sync answer, per series the
first open occurrence, as the Google Tasks app shows them. Completing or deleting one would need an
unofficial write HA-GTasks doesn't do either, and a wrong guess could damage the series, so these
are planned in Planner and completed in Google Tasks (Wim agreed). Google tasks now wait for
Google's times (cached between starts) so they never show without their time first, and the option
moved under the Google account it reads (Wim's requests).

## 2026-12-04: Save live only where it makes sense

Wim: "make sure things only get saved 'live' where it makes sense and is not sensitive, other
places a save button". Typing a date on the PC was buggy because every keystroke of the year
(0002, 0020, 0202) saved the task. Now:
- **Bewaren button**: the task panel on the PC and the website (title, notes, status, deadline and
  its time, planning, time slot, leaving a meeting), as Android already did. Event and time entry
  panels already had one.
- **Live, as before**: dragging in the calendar (with "Ongedaan maken"), reordering or removing
  tasks in a slot or meeting, filters and periods, settings, and the running timer's description
  and extra fields (Time Tracker parity: a running timer keeps what you type).
- Every date field (`DateInput`) reports only a complete date, so a half-typed one is never used.

## 2026-12-04: Start only for Google tasks planned in Google

Wim: show an end time only where the connected service keeps one, or where the planning
consciously lives in Planner. Google Tasks keeps a day and at most a start, so a Google task whose
planning is in Google Tasks shows only its start (the calendar block keeps its length). The repeating
tasks only the sync service shows have no working link, so Openen in Google Tasks opens
tasks.google.com itself for them.

## 2026-12-04: Follow-ups of the security and bug check

Wim decided on the open points of the check:
- **Extra Google accounts are no Planner accounts.** Their sign-in leaves out the `profile` scope
  and the server refuses a token without it as an identity (`docs/planner-spec.md`, section 3).
  Chosen over a server-side list of extra tokens: nothing new is stored, and it holds even when an
  app never hands the token to the server. Extra accounts connected earlier keep working as before
  until they are connected again.
- **The website can't be framed.** `web/public/_headers` (Cloudflare serves the files itself) and
  the server's own pages send `X-Frame-Options: DENY` and `frame-ancestors 'none'`. A rate limit is
  a Cloudflare dashboard rule, not code.
- **Android opens web addresses only.** Links from Notion, ClickUp and Google go through
  `Context.openWeb` (`Links.web`): http(s) only, and a phone without a browser does nothing.
- **Left as it is:** two devices saving in the same minute (a real fix needs other storage than
  KV; the 409 merge covers the normal case) and the unsigned Windows installer.
- Switching to another Google account after an expired sign-in is already refused since
  "The main account stays the same account" (same day); signing out clears this device's data.

## 2026-12-04: Widgets take the wallpaper tint

Wim: "the theme is different from Assistant's widget (white instead of blue-ish)". The widgets'
background is the launcher's widget tone on Android 12+ (accent2 50, 800 in the dark, Glance's
`widgetBackground`) instead of the app's near-white surface, with 28dp corners.

## 2026-12-04: A repeating Google task keeps Planner's own planning

Wim noticed he could change the time of a repeating Google task in Planner. Planner can't write a
repeating task's time to Google, so the change went to Planner's `plans` but Google's time was put
back over it on the next read. Now a repeating task with a planning in Planner keeps it (day and
time), only in Planner; without one it shows Google's day and time. This applies when the source's
date is the planning; with the date as the deadline, the planning was already Planner's own.

## 2026-12-04: What can't be written to the service is read-only

Wim: "Als het niet naar de service kan geschreven worden, moet het alleen-lezen zijn, punt. Voor
alle services. Eén uitzondering: als de service geen planner datum veld heeft (notion, clickup) dan
mag dat in Planner bewaard worden." This replaces the earlier choices to keep a Google task's time
in Planner (2026-12-03) and a repeating Google task's planning in Planner (above). Now:
- Google Tasks with its date as the planning: the day goes to Google; a time only through Google
  Tasks times (written with the day), otherwise the planning is a day. A failed write keeps nothing
  in Planner. A repeating task's date and time, and everything of a task only Google's sync service
  shows, are read-only. Old times in `plans` for these tasks are ignored and removed.
- ClickUp's due date as the planning shows only its start, as Google's: ClickUp keeps no end.
- The new-task form shows no deadline where the source has none.
- An invitation organized by someone else can't be dragged on the Windows calendar (it already
  couldn't be resized, and couldn't be edited in its panel).
- With the date as the deadline, Google Tasks and ClickUp have no planning field, so the planning
  stays in Planner (the exception); a repeating Google task's deadline is read-only.

## 2026-12-04: Nothing of one account reaches the next

Wim asked for a check that data on a device can't end up in another account (it had happened in
another app). The server keeps everything per Google account and needed no change; a timer push for
another account is ignored because its project isn't in this account's settings. On the devices
the check found these gaps, all around signing out of the main Google account and signing in with
another one, and closed them on Windows, the website and Android alike:

- A Notion or ClickUp sign-in the server never got (from before the server kept them) stayed on
  the device and would have been uploaded as the next account's. A disconnect that still waited to
  be sent stayed too and would have removed the next account's connection with the same number.
  Both go with the sign-out now.
- On Android a load that was still running when the account signed out put its events, tasks and
  time entries back on screen and in the offline copy. A load now checks that the account is still
  the one it started for before it keeps anything (`PlannerRepository.sessions`).
- Device-only choices that name the old account's projects stayed: the projects left out of Taken
  and Tijd and their filters, the project of the last timer, the opdracht remembered per task.
  They go with the sign-out; the view, the date and the theme of the device stay.
- A sign-out that was cut short (the app closed between removing the sign-in and removing the
  data) is finished at the next start (a `signing out` mark on the device). As a second net, a
  start without a main Google account, and a first sign-in after one, drop whatever is still
  loaded.
- A sign-in after an expired one is the same account only when both e-mail addresses are known
  and equal (`mainOwner`, Android `MainSignIn`). When one is unknown it can't be told from another
  account, so the device starts empty: both documents with their unsent changes are dropped and
  read again from the server. A different known address was already refused.

May be useful for the other apps with accounts; that is Wim's call per app.

## 2026-12-04: A quick swipe is never undone by the answer to an earlier one

The emulator check "five quick swipes move five weeks" failed three runs in a row (four weeks).
The grid moves its own first day at once and tells the view model, which answers a moment later.
When that answer came while the finger was already dragging the next swipe (no glide runs then),
the grid took the older week from the answer and lost a swipe. The grid now remembers the days it
told the view model (`SwipeEchoes`) and treats those coming back as its own, whatever it shows by
then; a day from elsewhere (Vandaag, the date picker) still takes over.

## 2026-12-04: Windows and the website always open on Kalender, today

Wim asked that Planner always opens on Kalender on today, on every platform. Android did this since
2026-12-03 (`StartView`); Windows and the website still restored the last tab and date. They now
start on Kalender and today (the view stays), and come back there after 10 minutes out of sight,
as Android does after 10 minutes in the background. "Out of sight" is minimized or closed to the
tray on Windows (two new main-process events, `hide` and `minimize`, sent as `window:away`) and a
hidden tab on the website; only losing the focus to another window next to it does not count, so
a glance at another app keeps the place. An open side panel also keeps it, so nothing typed is lost.

## 2026-12-05: A widget's "+" asks what to make

Wim: "The + on a widget: first choose what to make." The "+" on the Vandaag, Planning and Agenda
en taken widgets used to open a new appointment straight away. It now opens the app with the same
choice "+" offers there (Afspraak, Tijdslot, Taak and, with time tracking, Timer), in the Material 3
bottom sheet that a tap on a free time in the calendar already uses, without a time line; the
chosen form then starts as from "+" in the app. A bottom sheet and not a dialog, because dialogs
are only for yes/no/OK. The Timer widget's start button keeps opening the new-timer form at once:
it is a start button, not a "+".

## 2026-12-05: Rule for the line under settings rows (Android)

Wim approved one rule for the subtext under settings rows in the Android app, following Android's
own settings guidance ("show the setting status instead of describing the setting; longer
explanations on a second screen"): a value row shows its value; a row that opens a page shows that
page's state or nothing; a switch or action row gets one short sentence only for a consequence,
where data goes or an unfamiliar term; longer text goes below the group or on the page. It is now
in `CLAUDE.md` ("Subtext under settings rows"). Every settings row was checked against it: the main
page rows (Accounts, Agenda's, Projecten, Meldingen, Weergave), the calendar role lines, the
Notification, Display and Time tracking rows, Back-up, and the Google Tasks times setting. All
already complied, so no screen or string changed. Windows and the website were not checked and
could follow if Wim wants.

## 2026-12-06: Google Tasks' deadline read from its own slot; refresh reads Google's times now

Wim set a deadline in Google Tasks and it didn't show in Planner. A record as Google's own Tasks
web app receives it shows the deadline in the task's details at index 18, shaped like a schedule
without a clock (`[null, [y, m, d], null, timeZone, null, [epochSecond]]`). `findDeadline` now reads
only that slot instead of searching the record for "the one other day" (that guess gave nothing as
soon as any other day was in the record). Google refuses a deadline on a repeating task. Planner
read Google's times and deadlines at most every five minutes, also on the refresh button, so a
deadline just set in Google could stay away for minutes after refreshing: the refresh button
(Windows, website) and pull-to-refresh (Android) now read them at once; automatic refreshes keep
the five-minute limit.

The Tasks API turned out to return Google's deadline too, as an undocumented `deadline`
(`{date: {year, month, day}}`), so every Google task now shows it, also without Google Tasks times.
Google ignores that field on a write (POST and PATCH tried), and a Planner write of the title, notes
or date leaves it alone. Wim asked whether Planner can write it: the Google Tasks app's own Sync
write with only the deadline slot in its changed fields works (tried on a test task, read back), so
with Google Tasks times on, the deadline is editable as a day (`PUT /gtasktimes/deadline`), except on
a repeating task, which Google refuses. Without them it stays read-only (Wim's rule of 2026-12-04).

## 2026-12-05: Google Tasks' date is the planning, its own deadline the deadline

Wim: "Google Tasks has a separate deadline property now: regular date and time goes in Planning,
and Deadline date and time goes in Deadline." The Tasks API reference (updated 2026-12-01) still
has only `due`, now described as "the day that the task should be done ... It doesn't represent the
deadline of the task", and its discovery document (revision 20261201) has no deadline field. So
Google's date (with its time through Google Tasks times) is always the planning (`dateIs` is no
longer a choice for Google Tasks), and the deadline is read from Google's sync service, the same
read as Google Tasks times. Its place in Google's data isn't documented anywhere (see 2026-12-06 for
where it turned out to be). Google keeps no time for a
deadline and Planner can't write it, so it is read-only (Wim's rule of 2026-12-04). Without Google
Tasks times a Google task has no deadline field.

A task only Google's sync service shows (`gOnly`) is now only an occurrence of a repeating task.
Wim deleted a single task in Planner and it came back as a read-only "repeating" task: the Tasks API
no longer gave it, so the sync service's answer (cached for up to five minutes) brought it back. The
Tasks API decides which tasks exist; the sync service only adds the repeating occurrences the API
leaves out, and times and the deadline.

## 2026-12-05: Launcher shortcuts, jump list and a fuller tray menu

Wim asked for app shortcuts after all (he had dropped them on 2026-11-28), and approved a longer
tray menu. The same four actions everywhere: Nieuwe afspraak, Nieuwe taak, Timer starten or
stoppen, Taken (`AppShortcuts` on Android, `jumpTasks` and `menuItems` in `electron/tray.cjs`).

- **Android: dynamic shortcuts only** (`ShortcutManagerCompat`, already in `androidx.core`; no new
  dependency). Static shortcuts in XML can't name the Dev build's package (`.debug` suffix) and
  can't switch between Timer starten and Timer stoppen. They are published from `Background.update`
  (the same place as the timer notification and widgets) and only when the list changes, because
  Android limits how often an app in the background may change them. The icons are adaptive
  icons with a monochrome layer, so themed launchers draw them in the wallpaper's colours.
- **Windows: jump list through `app.setUserTasks`.** A task starts `Planner.exe --open=<action>`;
  the single-instance lock hands it to the running Planner, or the new window takes it once through
  `tray:launchAction`. Only the five known actions are accepted from the command line (`openAction`).
  The tasks use the app's own icon.
- Every action opens what already exists ("+" with a kind, the Taken tab, Stop), so there is still
  one form per action.

## 2026-12-06: Tray menu grouped as Windows does it

Wim found the tray menu "heel raar ingedeeld": the timer came first and Planner openen sat in the
middle. Windows tray menus open the app first, group the actions, put settings as check marks near
the bottom and end with the quit item. New order: Planner openen, Taken | the timer (running line,
start or stop, Mini-timer) | Nieuwe afspraak, Nieuwe taak | ✓ Start bij aanmelden | Afsluiten.
Planner openen now also leaves the mini timer. The jump list and the Android launcher shortcuts
follow the same order (Taken, timer, Nieuwe afspraak, Nieuwe taak) and stay at four at most, the
most a launcher shows (`AppShortcuts.MAX`); a test keeps the jump list in the tray's order. The tray
uses the settings' own words for the autostart setting ("Start bij aanmelden").

## 2026-12-05: Calendar files and links open in Planner

Wim asked that Planner "captures calendar links and files" on Android and Windows. Planner offers
itself, it doesn't take over: Android lists it next to other apps for .ics files, webcal links and
shared text; Google Calendar links only reach it when the user turns them on in Planner's app info
(the domain isn't Planner's, so it can't be verified). The Windows installer adds Planner to "Open
with" for .ics (electron-builder `fileAssociations`; a choice made before in Windows stays); webcal
is registered at start only when no other app has it, because electron-builder's `protocols` is
macOS-only and `setAsDefaultProtocolClient` would otherwise take it from Outlook. The Dev build has
its own file type name so removing it leaves the real app's. A webcal feed opens Google Calendar's
own subscribe page: the Calendar API can't subscribe to a URL and fetching the feed would be a new
host. Imported events get no guests (sending invitations for someone else's meeting would be
wrong); their repeat rule is kept. No new dependency, permission or host.

## 2026-12-05: Google calendar changes are pushed to the phone

Wim added an event and five minutes later it still wasn't in the widget: the phone loaded in the
background only every 30 minutes, and Doze stretches that. Polling more often costs battery for
nothing most of the time, so the calendars now come by push: the phone makes a Google Calendar push
channel (`events.watch`) on each shown Google calendar, Google tells the Planner server when one
changes, and the server sends the phone a small Firebase message (`{type: 'calendar'}`, normal
priority, one collapse key) so it loads the coming days and redraws the widgets. No new setup at
Google or Firebase: the channel uses the app's own Google sign-in and the server's existing
Firebase key, and Google no longer asks to verify the address's domain. The server stores nothing
new: the channel token is the Google account id with a signature. Firebase Cloud Messaging, so far
for the timer only, now also carries this message.

Considered and left out: running the channels from the server (it would need every user's Google
refresh token, which it only keeps for calendar sync), watching Android's own calendar store (only
with the "Agenda's op dit toestel" permission, and its sync writes would wake the app often), and
push for Google Tasks (it has none; ClickUp, Toggl and Notion: see the next entry). Those stay on
the 60-second refresh while open; the background refresh went from 30 to
15 minutes, the shortest Android allows. Windows and the website keep their 60-second refresh while
in sight, now with the tasks too, and slow down to every 5 minutes, calendars and time only, when
out of sight.

## 2026-12-05: ClickUp, Toggl and Notion changes are pushed too

Wim asked whether the push could cover the other services as well. Google Tasks has no push of any
kind and stays on the refresh. ClickUp and Toggl let an account make webhooks through their API, so
the phone makes them itself with the sign-ins it already has: no setup for Wim, no new host (the
webhook calls go to `api.clickup.com` and `api.track.toggl.com`). Their address carries the same
signed token as the calendar channels, so the server stores nothing for them. Notion only offers
webhooks on the connection itself, set up once by hand in its integration settings, and an event
only names the Notion workspace. Wim agreed (decision card) that the server keeps a small list of
which Google accounts' Notion sign-ins reach which workspace, so it knows whose phones to tell; Notion's
signature is checked with its verification code, kept as a Cloudflare secret. For pasting that code
back into Notion the server shows it at `/push/notion` for half an hour after Notion sends it.
Considered and left out: having the server make the ClickUp and Toggl webhooks (it would have to read
the synced settings for every account on its 15-minute run, which the Free plan's limits don't
leave room for), and a webhook per Notion database (Notion doesn't offer it).

## 2026-12-05: Notion properties in the order of the database's first view

Wim asked why the task form showed Notion's properties in a different order than Notion. The
`properties` map of `GET databases/{id}` has no order. Notion added views to its API in 2026
(`GET views`, `GET views/{id}`, `Notion-Version: 2026-03-11`); a view's `configuration.properties`
lists its columns in order. Wim asked to take the order from the database's default view, so both
apps read the first view (the first tab) and keep that order for 30 minutes per database. Only those
two calls use the newer Notion-Version: the other calls stay on 2022-06-28, because moving them all
would change how databases and data sources are addressed. Same host, no new network access.

## 2026-12-05: Google's birthdays as a calendar of their own

Wim asked for Google's built-in birthdays in Planner. Google moved them out of the old "Birthdays"
calendar into each account's primary calendar as events of type `birthday`, so Planner reads them
from there (`eventTypes=birthday`) and shows them as a separate, read-only calendar "Verjaardagen"
with its own colour and switch, made by the app (id `<primary id>#birthdays`), not stored anywhere.
No new scope, host or stored data. Google's own birthday notification setting can't be read through
the API (birthdays come without reminders), so Planner has its own setting in Meldingen; a reminder
set on one birthday in Google is still followed. Two keys were added to `notify` in the synced
settings (`birthdays`, `birthdayAlerts`); older app versions keep them untouched.

## 2026-12-05: Opslaan at the bottom, linked task on a time entry

Wim found Verwijderen in an odd place on Android's task screen and asked for the save action at the
bottom with Verwijderen next to it, and for "Opslaan" instead of "Bewaren" (the CLAUDE.md wording
table already says Opslaan). Every Android edit screen now has one bottom bar (Verwijderen outlined,
Opslaan filled), matching the PC side panel's footer; the delete icons left the top bars. A time
entry now shows the task it is linked to (Android and PC), and the PC task panel lists its time
entries as the phone already did. The planned mark in Android's task rows takes the same grey as the
deadline flag, as on the PC (a late deadline stays red). No new data, host or dependency.

## 2026-12-05: Calendar colours are written to Google; one panel-actions row

- **Calendar colour.** Wim: "Kleur van agenda aanpassen in planner = doorvoeren in Google." A colour
  picked in Planner's settings is written to the account's calendar list (`calendarList.patch`,
  `colorRgbFormat=true`, a black or white text colour by contrast), which the `calendar.calendarlist`
  scope Planner already has allows. Planner's own colour override is then dropped, so Google is the
  one place the colour lives (Wim's rule that a field the service holds is the service's). The
  Verjaardagen calendar and phone calendars keep a Planner colour: Google holds none for them.
- **Panel buttons.** Wim found the buttons of new, edit and filter panels still inconsistent after
  several UX rounds. Instead of fixing each screen again, every Android sheet and full-screen form
  now takes its buttons from one `PanelActions` row (actions as data, the screen can't style them),
  and Windows/web keep theirs in `PanelActions` with a fixed hierarchy. A source-scanning test on
  each platform (`PanelActionsRuleTest`, `panelActions.rule.test.js`) fails when a screen builds a
  panel button itself. Details in `docs/design.md`.
## 2026-12-05: One look per pattern, written down and tested

Wim found basic inconsistencies again after many UX rounds ("Het gaat natuurlijk niet alleen om
knoppen"). Every screen of both apps was laid side by side and each pattern got one look:
the title is always the heading (no "Titel" box), every field starts with its concept's icon
(`fieldIcons.jsx` on Windows/web, the same concepts as Android's rows), Android forms use flat
rows with one drop-down look and dates as text, two-option choices such as Bezet / Beschikbaar are
connected buttons, Begin / Einde everywhere, and help lines left out. The rules are in
`docs/ui-rules.md`; `UiRulesTest` (Android) and `uiRules.test.js` (Windows/web) scan the source and
fail on a screen that drifts. No new data, host or dependency.

## 2026-12-06: Eight denser widgets

Wim asked for widgets that show as much as possible, Material 3 Expressive, and approved the
mockups in full ("Prachtig! Go."). Planning absorbs Vandaag and Planning in twee kolommen (width
decides), Agenda en taken absorbs Agenda naast taken, Taken gains counts and stop; Nu replaces
Volgende and Timer, Dag is a new timeline (taking Vandaag's place), Week is redrawn, Tijd shows time
worked, Maand is new. Placed widgets keep working because the receivers keep their class names
(Vandaag → Dag, Volgende → Nu, Timer → Tijd); the two removed receivers mean a placed "Planning in
twee kolommen" or "Agenda naast taken" disappears and has to be added again as Planning or Agenda en
taken. Glance has no canvas, so timelines are boxes placed with padding in stacked layers of ten.
Widgets never tick a task off (Wim: "beter niet", it would write to Notion or ClickUp). No new data,
host, permission or dependency.
## 2026-12-06: No change of another device or of Google itself is written over

Wim, 2026-12-06: Planner is his daily app and must never lose or overwrite data. An audit of every
write path found these gaps, closed on every platform:
- Synced settings and planning merged per top-level key, so two devices that changed different
  projects (all in `projects`) or calendars (all in `cal`) lost one change. Now a three-way merge
  against the version the device last synced, per key and per project (`windows/src/lib/merge3.js`,
  Android `SyncMerge.merge3`, the same rules; spec section 3). Same value changed on both: the
  device that saves last wins.
- Android: a settings change made while a sync took in a newer copy could put the older values
  back. `DocSyncer.update` now gets the copy the change was made from and applies only the change;
  every read-change-write of the stored copy holds a lock, and a quicker next change no longer
  cancels the store write of the one before.
- The PC and the website went back to an older copy when the server's read lagged behind a save;
  a pull now only takes a newer copy.
- Saving the event panel wrote fields that weren't touched (Android: title, times and free/busy;
  PC and web: title and free/busy), putting back a change made in Google Calendar since loading.
  Now only changed fields are written.
- PC and web built the guest list (adding guests, your own RSVP) from the loaded copy, which could
  undo a guest's answer given since; the list is read from Google first (Android already did).
- The server: when the account's writer can't be reached a save is refused (503) instead of going
  straight to KV around it; the app keeps the change and sends it again.
Kept as it was, on purpose: no `If-Match`/etag on event saves. With only changed fields written,
an etag would mostly refuse saves for harmless changes (a guest's RSVP changes the etag); the
offline queue already checks the item's change time before sending a queued write again.

## 2026-12-06: Every Google Calendar colour

Wim asked whether Planner has an equivalent for every Google Calendar colour option. Checked against
Google's `colors.get` palette: the 11 event colours (`colorId` 1–11, read, written and shown with the
colours Google Calendar shows) were complete on both apps. Calendar colours were not:
- Google offers 24 calendar colours, Planner's picker only the 11 event colours. A calendar's colour
  picker (Android, PC, web) now offers all 24 in Google's order, with Google's names in every
  language (the 13 extra: Radicchio, Kersenbloesem, Pompoen, Mango, Citroen, Avocado, Pistache,
  Eucalyptus, Kobalt, Blauwe regen, Amethist, Berk, Cacao). Projects keep the 11 event colours,
  because a project's colour goes to its events.
- For its own 24 colours the API still reports the old, paler colours (`backgroundColor`, e.g.
  Pauw as `#9fe1e7`), so Planner showed calendars paler than Google Calendar does. Those are now
  read as the colour Google shows (Pauw `#039BE5`); a colour of your own stays as it is.
- Picking one of the 24 writes Google's own colour (`colorId` plus its old `backgroundColor`), so
  Google Calendar shows it under its name instead of as a custom colour. Any other colour is still
  written as a custom colour (`colorRgbFormat=true`).
No new data, host or dependency.

## 2026-12-06: Google Maps places under an event's location

Wim asked for autocomplete on an event's location, "not only addresses but also Maps places". His
request is the approval for the new host `places.googleapis.com`, called from the worker only.
- Google Places API (New): Autocomplete (New) while typing and, on a pick, Place Details (New) with
  only `formattedAddress` (an Essentials field), both with one session token per typing session so
  Google bills a session that ends in a pick as one Place Details call. The place's name comes from
  the suggestion, so no Pro field (`displayName`) is asked for. The location written is
  "Name, address", the way Google Calendar shows a place.
- Through the worker (`/places/`, `worker/src/places.js`), not from the apps: the Maps key stays a
  Cloudflare secret (`PLACES_API_KEY`), only signed-in Planner users can spend it, and the website's
  CSP needs no new host. Nothing is stored.
- No device location is sent: the region of the system locale biases the results. No location
  permission on Android.
- Google's terms ask for "Google Maps" next to places shown without a map: a small gray (white in
  dark mode) line under the suggestions, never translated. Not a help text.
- Windows had no location field on new or existing events (only on events from a calendar file);
  it now has the same field as Android, on both.
- No new dependency.

## 2026-12-06: Google Tasks times per Google account

Wim's Google Tasks lists live on more than one Google account, and Google Tasks times had one
connection under the main account. Wim asked for a page per Google account (the main one too)
with an information block about "Google Tasks (geavanceerd)" (an exception to his no-help-text
rule he made himself) and a connection on each page. The worker now keeps a list of sealed
sign-ins (`gtt:<sub>` → `{accounts: [...]}`, at most 10), reads every one and tags each task with
its account's e-mail; a write looks the task up in the account named first, then the others. The
first version's single sign-in reads as a list of one, and an older app's disconnect (no e-mail)
still forgets everything, so nothing breaks before every device is updated. The connect check is
now against the account's own task lists (read with that account's sign-in), not Planner's
sources of any account.

## 2026-12-06: Ticking a task off always asks first, also from a widget

Wim, 2026-12-06: "Kan je wel voor het afvinken van taken een bevestiging vragen? Dat geldt ook voor
de telefoon en desktop app. Eerder hadden we voor widgets beslist geen afvink knop te doen maar dat
kan dus wel als je bevestiging vraagt." So every tick-off (the status circle on a task row, Voltooien
on the task panel, the widgets' new tick circle) asks "Taak voltooien?" before anything is written,
and the earlier "widgets never tick a task off" is reversed. Ticking off now works for every source,
not only Google Tasks: Notion gets the first status of its Complete group, ClickUp the list's done
(else closed) status; a source without such a status shows no circle (read-only rule). The widget's
question is a small see-through activity over the home screen, since a widget can't show a dialog
itself. Windows' "Voltooid" button became "Voltooien", the same verb as on Android. No new data,
host, permission or dependency.

## 2026-12-06: Searchable dropdowns

Wim: "Zorg je ervoor dat dropdowns met veel opties doorzoekbaar zijn?" Every dropdown now goes
through one shared component per app: Windows/web `Select` (`components/Select.jsx`), Android
`OptionsMenu` (`Common.kt`, under `ChoiceField`, `MultiChoiceField`, `ChoiceRow` and `MenuRow`).
More than 8 options and the menu opens with a search field on top; the same matching on both
apps (`lib/optionSearch.js`, `ui/OptionSearch.kt`: case and accents ignored, every typed word
must be in the option). Up to 8 options stay as they were: on Windows/web the system's own
select (its look and keyboard), so only lists that need it change. A long list on Windows/web
opens the multi-select's menu, which gained the same search. No new dependency. Rule tests
(`select.rule.test.js`, `UiRulesTest`) fail when a screen builds its own dropdown again.

## 2026-12-06: A Wear OS watch app

Wim approved the mockups ("Ziet er goed uit") and the Play services Data Layer library
("Bibliotheek is ok"). The watch app lives in `android/wear` as a second module of the Android
project; it is not on the Play Store and is installed from the release with adb (installation.md).
- **Same application ID and signing key as the phone app** (`to.wim.planner`, `.debug` for debug
  builds). The Wear OS Data Layer only connects a phone and a watch app that share both; never
  change either. Debug builds pair only within one CI run (each run's own debug key).
- **The phone does everything with the services.** The watch has no network access, no sign-in
  and no Planner server calls: the phone sends a snapshot (a DataItem at `/planner/snapshot`,
  rebuilt with the widgets and sent only when it changed) and runs the watch's taps (messages at
  `/planner/action`, answered at `/planner/result`) with the same code as the phone's own buttons.
  So nothing new goes online and the network rules in CLAUDE.md are unchanged.
- **What phone and watch say** is in `android/shared` (`WatchModel.kt`, kotlinx.serialization
  JSON), compiled into both apps through a shared source folder rather than a third module.
  Unknown fields are ignored, so an older watch keeps working with a newer phone.
- **Ticking off a task on the watch asks first**, as on every other device (Wim, 2026-12-06).
  Starting a timer while one runs asks "Timer wisselen?". A timer that needs a field filled in
  (a required description, an opdracht) answers "Rond af op je telefoon". The phone decides
  that with what Notion holds at that moment, never with what the watch was last told (2026-12-11:
  a timer started on the PC with every field filled in could not be stopped on the watch, because
  the phone only knew the timer from its push message, which carries no extra fields).
- **Versions:** worked out once in the root `build.gradle.kts`, so the phone and the watch app of a
  release have the same version; the release adds `Planner-Watch-x.y.z.apk` and its mapping file.
- **New dependencies:** `com.google.android.gms:play-services-wearable` (the Data Layer, in both
  apps; approved by Wim) and, in the watch app only, the AndroidX Wear libraries: Wear Compose
  Material 3, foundation and navigation (the app's screens), Tiles and ProtoLayout Material 3
  (tiles), Watch Face Complications data source (complications) and Wear Ongoing (the running
  timer on the watch face). All are Google's own, actively maintained libraries for Wear OS; there
  is no other way to make tiles or complications.
- Minimum Wear OS 3 (Android 11, API 30), the oldest version Google still updates watches to.
- The phone's own timer notification is not bridged to the watch (Android doesn't bridge ongoing
  notifications), so the watch shows its own ongoing notification while a timer runs.

## 2026-12-06: Tijd's period toggles back on the tab, Zonder deadline by planning

- Wim asked for Deze week, Deze maand and Altijd as visible toggles on Tijd again (they moved into
  Tijd's filter on 2026-12-05, PR #128). They are a segmented control (Windows/web) and a connected
  button group (Android) on Tijd's bar. Aangepast, two chosen days, stays in Tijd's filter; there is
  one period on the device, so the two never disagree. Only Aangepast counts as a filter (the dot,
  Wissen).
- Taken's Zonder deadline group sorts by planning: planned tasks first by day and time, then the
  unplanned ones.
## 2026-12-06: Widget tick circle is only a mark; widget buttons are at least 48dp

Wim, 2026-12-06, the same day: "Ik vind ook dat dat rondje op de widget veel te klein is om
functioneel te zijn. Je mag dat rondje behouden want ik vind het een goede manier om taken en events
te onderscheiden, maar het hoeft niks te doen. Ook op andere widgets: enkel als de knop groot genoeg
is moet het functioneel zijn." So ticking off from a widget is gone again (the see-through
"Taak voltooien?" activity is removed); every widget task row starts with the same small circle in
its project's colour, whether or not the task can be ticked off, and tapping it opens the task like
the rest of the row. A widget control now reacts to a tap only within Material's 48dp touch target:
the "+", play and stop keep their look inside a 48dp touch area, and the 8dp "worked today" strip
no longer reacts on its own. `WidgetTaskRowRuleTest` guards both. Ticking off in the app, on the PC
and on the watch is unchanged.

## 2026-12-06: Calendar colours go to Google with black text

- **Why:** Wim found that picking a calendar colour failed on every calendar ("Opslaan in Google
  Agenda lukte niet."). Google's calendar list only accepts `#000000` or `#ffffff` as
  `foregroundColor` and answers "Invalid foreground color" to anything else, even the `#1d1d1d` its
  own `colors.get` lists for every calendar colour, which Planner sent for its 24 named colours
  since 2026-12-06 (PR #137). Tried against the live API: `#1d1d1d` → 400, `#000000` → 200.
- **How:** the named colours are written with `#000000` text (Android and Windows/web); a colour of
  your own keeps black or white by contrast. A test on each platform checks that every colour goes
  out with black or white text.

## 2026-12-07: A project and colour on meetings you were invited to

Wim: "I can't select a project on a meeting with invitees?" The Project and Kleur rows were
disabled with every other field on an invitation (an event with guests that you don't organise).
Both are kept on your own copy of the event: `extendedProperties.private` is private to the copy
in that calendar and `colorId` is per calendar too, so Google lets a guest set them and nobody
else sees them. They are now editable on every event in a writable calendar (Windows/web
`canStyle`, Android `EventStyle.canSet`). A change of only these two never asks whether to notify
the guests, on your own meetings too, since there is nothing for them to see; on a repeating
invitation the scope question leaves out "Deze en volgende afspraken", which would create a new series of
your own.

## 2026-12-06: An event's project and colour live on the Google event

Wim: "Is het een idee dat we aan events een optie toevoegen om het toe te wijzen aan een project en
dat het dan de kleur van dat project aanneemt en dat te koppelen taken gefilterd worden op dat
project? Trouwens in Google agenda kan je per event de kleur manueel overschrijven, kan je die optie
toevoegen?" Following his rule that Planner keeps no copies of what a service can't hold, the
project is written into the event itself (`extendedProperties.private.plannerProject`, private to
the calendar's owner, invisible in Google Calendar), not into the planning document. The colour is
Google's own `colorId`, so Google Calendar shows it too. A project without a colour of the event's
own writes the nearest event colour and marks it as automatic (`plannerAutoColor`), so Planner can
tell the project's colour from one picked by hand, in Planner or in Google Calendar. Order: own
colour, then project, then calendar. Before this, Android put Planner's calendar colour above an
event's own colour and Windows/web ignored the event's colour; both now follow Google Calendar
(an event's own colour wins).

## 2026-12-06: Niet ingepland / Alle on Taken, Tijd's period toggles in its filter too

- Wim asked for a Niet ingepland / Alle toggle on Taken (phone and PC), and for it and Tijd's Deze
  week / Deze maand / Altijd to be in the filters as well. Each is one value on the device, shown on
  the bar and in the filter, so the two never disagree. Both are view choices: no filter mark, and
  Wissen keeps them.
- Niet ingepland is its own value, not the date filter's Planning + Zonder datum: it also keeps tasks
  whose planning ended before today (they need planning again, as the Taken widget already counted
  them), and it combines with a deadline range ("unplanned, due this week").
## 2026-12-06: Several months side by side in the date picker

- **What:** the months that fold out under the period title show as many months side by side as
  the width allows, at most six: one on a phone or a narrow window, three or four on a normal PC
  window (Windows/web `lib/miniMonths.js`, Android `MiniMonthLayout.kt`). The first is the month of
  the chosen day; the arrows move one month. Today keeps its ring, the chosen day stays filled, and
  the days the calendar shows in Week and 3 dagen lie on a band.
- **Why:** Wim (2026-12-06): "Hier zou je wel minstens drie maanden kunnen tonen, nee? Hou wel
  rekening met verschillende venstergroottes." One month sat alone in a wide empty panel.
- **Rejected:** a fixed three months (too wide for a narrow window), and the chosen month in the
  middle (the months ahead are what people plan in).

## 2026-12-06: The watch follows the phone's look and words

- **What:** the Wear OS app, tiles, complications and timer notification use the phone's dark
  palette, its task status circle, event cards in the calendar colour, the same icons and strings,
  the phone's language setting and 12/24-hour clock, and show only a start for a task that keeps
  only a start (`Planning.noEnd`). The phone sends the language, clock format, status group and
  "no end" in the snapshot; older watches ignore the new fields.
- **Why:** Wim (2026-12-06): "Wear OS is niet consistent met de UI/UX van de telefoon-app en
  widgets", and end times showed on the watch for tasks that had none in the calendar.
- **Rejected:** a separate watch palette from seed #2b5bb5 (looked like another app), and the
  watch's own language (Planner on the phone may be set to another language than the watch).

## 2026-12-06: A sync never brings back a task deleted or ticked off in Planner

- **What:** the apps keep the task changes made in Planner for 10 minutes and lay them over every
  load: deleted or ticked-off tasks stay away, changed ones stay as changed, for loads that started
  before the change and for any load in the 2 minutes after it. A Google task deleted or ticked off
  is marked done in the Google Tasks times read last. Android `TaskEdits`, Windows and the website
  `lib/taskEdits.js`. A failed delete or tick now puts the task back in the list on Android (it
  stayed hidden until the next sync).
- **Why:** Wim (2026-12-06, Android): "Ik verwijderde net een taak, dan syncte hij en dan kwam de
  taak weer even terug tot ik opnieuw syncte." A load already running, Notion's query catching up
  later, and Google's times read up to 5 minutes before could each bring it back.
- **Rejected:** only loads that started before the change (as `EventEdits` does for events): a load
  started just after the delete still got Notion's old answer. A longer window: a page restored from
  Notion's trash should show again soon.

## 2026-12-06: The repository moved to wim-to/planner

The owner moved the repository from `wimvdon/planner` to **`wim-to/planner`**. Releases are
published there, and the Windows app now looks for updates there (`build.publish` in
`windows/package.json`). Apps installed before this change still ask `wimvdon/planner`; GitHub
redirects the old name to the new one, so they keep updating and pick up the new address with
their next update. The older entries above keep the old name as it was then.

## 2026-12-07: Wear OS day and date complications as Google's

Wim asked for the watch's day and date complications to look and behave like the ones Google bundles
with Wear OS (Calendar's Date, Day of week and Day and date). Planner now offers the same three, short
text only and without an icon, so they fit the same slots: Date shows the short month in capitals over
the day of the month, Day of week the short weekday in capitals, Day and date the weekday with the day
("Mon 7"). The watch face draws them from its own clock (no updates). Date keeps its long form from
#169 so faces already set up with it keep working. Google's patterns are not published; they were
matched from how the watch shows them. Google Calendar's calendar icon complication is not copied.

## 2026-12-07: Less background work on Android (battery)

Wim asked to look for battery drain without making sync less frequent. Three things ran more often
than anything needed them and now don't: the app's own clock kept ticking every second in the
background while a timer ran (now only while the app is in front); the timer notification was redrawn
every second with the screen off (now it pauses until the screen comes on); and every refresh redrew
all widgets, rescheduled all reminders and rebuilt the watch's snapshot two or three times, once for
each loading or error flag (now only when the loaded data or the settings change). The 15-minute
refresh, the one-minute refresh in front and the push messages stay as they were.

## 2026-12-07: Wear OS day and date complications: Google's full set and icons

After trying the first version, Wim sent screenshots of Wear OS's own date complications. Planner now
offers the same five under the same names (Date, Day of week, Day and date, Day and month, Time and
date), each with Wear OS's icon in the picker and above the text on the face: Material's empty
calendar page ("calendar_today"), and a clock ("access_time_filled") for Time and date. The text is in
capitals as on Google's faces ("MA" over "7 DEC"). Time and date reads the watch's 12/24 hour setting when the
face asks for the data.

## 2026-12-07: The watch shows Planner's reminders itself, so a tap opens them on the watch

Wim: "En de meldingen op wear os: mogelijk maken te openen met wear os app?" Android copies a
phone's notifications to the watch ("bridging"), and a tap on such a copy can only open the phone
app ("Open on phone"). So the phone now also sends each reminder it shows to the watch app as a
Data Layer message (`/planner/notice`, a `WatchNotice` with the phone's own title and text, to the
watches nearby that declare `planner_watch`), and the watch app posts it as its own notification
(`wear/…/Notices.kt`): a tap opens the appointment or task in the watch app, or its page when the
watch doesn't have it, and a long-running timer opens the timer. The watch app turns bridging off
in its manifest (`notificationBridgeMode` `NO_BRIDGING`, Google's documented way; the only Planner
notifications that were bridged are these reminders, the timer is ongoing and never was), so each
reminder shows once. Both copies carry the same dismissal id, so swiping one away clears the other.
No new dependency (the selective `BridgingManager` would need `wear-phone-interactions`) and no
extra background work: one message per reminder the phone already shows. A watch out of reach at
that moment doesn't get it later. The phone and watch apps from the same release go together:
an older phone app with this watch app shows no reminders on the watch.

## 2026-12-07: Windows app memory that grew for as long as it ran

Wim asked to check the Windows app for memory leaks. Every listener, interval and observer in the UI
and the Electron main process is removed or runs once, as it should. Three small lists only ever
grew: what this device just started or stopped (kept for Notion's one-minute lag, now forgotten after
it), the reminders already shown (now forgotten once they have left the schedule) and what a click on
a shown reminder opens (now the newest 50). The website shares this code and gets the same fix.

## 2026-12-07: A new event's change no longer gets lost when its first answer did

Wim made an event at 20:00, moved it to 19:40 and it came back at 20:00. Google had the event at
20:00 and never got 19:40. A new Google event gets its id from the app, so sending it twice can't
make two events. When the first try reaches Google but its answer is lost, the event waits in the
outbox, and a change made meanwhile is merged into that waiting create. Sent again, Google answers
409 (that id already exists), which counted as done: the change in it was thrown away. Now a 409 is
followed by a patch of the event with everything the waiting create holds; no answer keeps it for
the next try, an event deleted in Google meanwhile is told as gone. Same rule on Windows, the
website and Android (`outbox.js`, `Outbox.kt`).

## 2026-12-07: Watch reminders fall back to the phone's own notification

After v1.45.0 Wim got no Planner notifications on the watch at all: the watch app had turned
Android's copy of the phone's notifications off for good (`NO_BRIDGING`), so whenever the watch app
could not show a reminder itself (notifications not allowed on the watch, the watch app not found,
the message lost) nothing reached the watch. Now the phone decides per reminder: the watch app
declares the capability `planner_watch_notices` only while notifications are allowed there, the
phone sends the reminder to those watches first and makes its own notification local only when
one of them got it. Otherwise the phone's notification goes to the watch as before ("Open on
phone"). The manifest setting is gone. Still no new dependency and no background work beyond one
message per reminder; the phone's notification waits at most 4 seconds for the watch. The watch
app asks for the notification permission when it opens and, while it is refused, shows "Notifications
are off" on Kalender (Wim: "It should ask for that permission"), which asks again or opens the
watch's settings for Planner once Android no longer asks.

## 2026-12-07: Wear OS date complications: the lines Wear OS's own show

The day and date complications didn't show what Wear OS's own ones under the same name show (Day and
date was "MA 7" without the month, Day and month and Time and date had their lines mixed up). From
Wim's screenshots of Wear OS's own on a Pixel face (big line / small line): Date "DO" / "24", Day of
week "DO", Day and date "DO" / "24 MEI", Day and month "MEI" / "24", Time and date "24 MEI" / "10:09".
Planner's now match, still in the watch's language and in capitals.

## 2026-12-07: Wear OS date complications: the title goes on top

After v1.45.2 Day and date read "24 MEI" over "DO" on Wim's Pixel face: the face draws a complication's
title above its text. Wear OS's own put the upper line in the title, so Planner's now do too (Date title
"DO" / text "24", Day and date "DO" / "24 MEI", Day and month "MEI" / "24", Time and date "24 MEI" / the
time).

## 2026-12-08: An MCP server on the worker, so Claude can use Planner

Wim asked for an MCP server hosted on the worker ("Hosted on the worker, no?"), so Claude in
claude.ai, the Claude apps and Claude Code can read and plan his agenda, tasks and timers. It is
`/mcp` on planner.wim.to (`mcp.js`, `mcptools.js`, `mcpauth.js`, `docs/mcp.md`). Choices:
- **No new dependency.** Cloudflare's Agents SDK (`McpAgent`, `workers-oauth-provider`) would add
  packages, a Durable Object per session and a KV store of OAuth grants. The worker has none and the
  protocol is small: JSON-RPC over one POST, answered with JSON, without sessions (the 2025
  versions and 2026-07-28, which drops sessions anyway).
- **Nothing stored.** Like the apps' sign-in, the OAuth server keeps no grants: the client id is the
  signed list of redirect addresses, the code and the tokens are sealed with `STATE_SECRET`
  (label `planner-mcp:`). The access token carries the Google access token, the refresh token
  Google's refresh token. So no change to what the worker may store (CLAUDE.md). The price: a
  code or refresh token can't be revoked one by one; codes live 2 minutes and need the PKCE
  verifier, and removing Planner's access in the Google Account ends every sign-in.
- **Only Claude's redirect addresses.** Dynamic Client Registration accepts only
  `https://claude.ai/api/mcp/auth_callback`, `https://claude.com/api/mcp/auth_callback` and
  loopback addresses on any port (Claude Code), so a link to the sign-in can't send someone's
  Planner to another website. No Client ID Metadata Documents: that would make the worker fetch
  documents from addresses Claude names, a new kind of network access; Claude falls back to DCR.
- **The main Google sign-in, through the existing callback.** The sign-in asks Google for the apps'
  own scopes and comes back on `/auth/google/callback`, so nothing changes in Google Cloud. The
  tools then use the same data as the apps: the synced settings and planning, and the Notion,
  ClickUp and extra Google sign-ins the server keeps (`tokens.js` now lends them to the tools with
  `serviceToken`, renewed as `GET /tokens` does).
- **First tools:** calendars and events (list, create, update, delete), projects, tasks (Notion,
  ClickUp, Google Tasks; read only) and Notion timers (running, start, stop with the project's
  rounding and required fields, and the phones' timer notification). Not yet: Toggl, changing
  tasks, planning a task into a slot, Google Tasks times.
- No new network access: the tools call Google Calendar, Google Tasks, Notion and ClickUp, which
  the worker already reaches.

## 2026-12-08: the MCP page is "AI assistants", and ChatGPT may sign in

Wim: the settings page is named for any AI assistant (Claude and ChatGPT as examples), not for
Claude alone. So that this is true, the MCP sign-in also accepts ChatGPT's two return addresses
(`chatgpt.com/connector_platform_oauth_redirect` and `chatgpt.com/connector/oauth/<id>`). Other web
assistants still need their address added on purpose; every other address stays refused.

## 2026-12-08: an invitation's answer is confirmed, then sent and saved in one step

Wim: tapping Ja / Nee / Misschien sent the answer at once, but left the screen with Opslaan
enabled; Opslaan then asked whether to notify the guests, which looked like a second email, so he
cancelled instead. Now the answer is asked once ("Antwoord versturen?" / Versturen), then sent
(Google mails the organizer, `sendUpdates=all` on your own attendee entry, as before) and any other
change on the screen (on an invitation only the project or colour, which never asks about the
guests) is saved with it. The phone closes the screen as after Opslaan; Windows and the website
keep the panel open, as after Opslaan there. Opslaan is greyed out on an existing event while
nothing differs from the event, in both apps, so an unchanged invitation never offers a save.

## 2026-12-08: the timer notification no longer redraws itself (Android, issue #217)

Wim saw 3+ hours of background battery use while a timer ran. Most of that is how Android counts a
foreground service (as background use for as long as it runs, also when it does nothing), but with
the screen on the service also rebuilt the notification every second. The service stays, because
Android only colours a whole notification for a foreground service, but it no longer ticks:
Android's own clock counts the elapsed time in the notification's header (`setUsesChronometer`),
instead of the 00:12:34 line. Dropping the service (and the colour) was considered and left out:
the idle service costs next to nothing. The Nu widget's clock is redrawn once when the timer
reaches its first hour by one alarm (`Alarms.widgetHour`) instead of by the tick.

## 2026-12-09: Tapping the hour column or the all-day row creates; "+" uses the shown day

Wim asked to tap the hour labels and the all-day row of the calendar to make a new item at that
hour or for that whole day, and for "+" to make it on the day the calendar shows instead of
today. A tap on the hour column uses the first day shown (in the day view: that day). The
all-day choice offers only Afspraak and Taak, since a time slot and a timer need times. New
all-day events start free, as Google Calendar does; timed ones stay busy. Both apps behave the same.

## 2026-12-09: The age on Google's birthdays

Wim wanted the age on birthdays ("Jan (42)"). Google's birthday events carry no year of birth, but
they name their contact (`birthdayProperties.contact`). Planner reads that contact's birthday from
Google Contacts (`people:batchGet`, birthdays only) and works out the age itself, rather than
building its own birthdays calendar from all contacts. No new scope or host: the read-only contacts
scope and people.googleapis.com are already used for guest suggestions. The years stay in memory
on the device; nothing is stored or sent to the Planner server.

## 2026-12-09: the running timer as a Live Update, without a foreground service (Android, Wear OS)

Wim asked why the timer wasn't an Android 16 Live Update and agreed to the switch. The foreground
service (2026-11-29, kept in #217 only for the full project colour) goes: Android counted it as
hours of background use even while it did nothing. The timer notification asks to be promoted
(`setRequestPromotedOngoing`, permission `POST_PROMOTED_NOTIFICATIONS`, no prompt): at the top of
the shade and the lock screen and a status bar chip whose time Android counts (`setUsesChronometer`
with `setWhen`). Android only promotes a notification that isn't colourised, so the project's colour
is now an accent (icon and title) instead of the whole card; that was the trade-off Wim accepted.
Older Android versions show the same ongoing notification. The permissions `FOREGROUND_SERVICE` and
`FOREGROUND_SERVICE_SPECIAL_USE` are gone. On Wear OS 7, Live Updates can bridge from the phone, but
the watch app already shows its own timer, so the phone's stays local (`setLocalOnly`) and the watch
app's own notification asks to be a Live Update as well (its status chip shows the time), keeping
its Ongoing Activity for older Wear OS. Sources:
[Live Updates](https://developer.android.com/develop/ui/views/notifications/live-update),
[Live Updates on Wear OS](https://developer.android.com/training/wearables/notifications/live-updates).

## 2026-12-09: making appointments and tasks on the watch, without a new library

Wim asked for appointments and tasks made from the watch. The title is asked with Wear OS's own
text input (speech, keyboard, handwriting): the `android.support.wearable.input.action.REMOTE_INPUT`
intent with a platform `android.app.RemoteInput`, the same intent AndroidX's `wear-input` library
(`RemoteInputIntentHelper`) builds. Using the intent directly avoids adding that library for two
constants. The form is kept short (title, day, start, length, calendar; title, list, day) because Wim
wants the watch stable and neat rather than full of features; everything else is done on the phone.
The phone makes the item with its own code (`watch/WatchActions.kt`), so the services see the same
requests as from the phone's forms; nothing new goes online.

## 2026-12-09: phone and PC brought to the same features (Wim: "een volledige review van alles wat niet feature parity is")

A review of the phone app against the PC app and the website (calendar sync left out: desktop and
web only by design). Made the same:

- The PC's new Tijdslot takes its tasks before it is made, and the PC's new Afspraak has a
  description, as the phone's (and as an existing event's panel on both).
- "Wijzigingen weggooien?" when a form with changes is closed by hand, now also on the PC and the
  website (`lib/leaveGuard.js`). Closing after a save, create or delete never asks.
- "Lopende timers" on top of Tijd when more than one timer runs, now also on the PC and the
  website (before only in the Windows mini timer, so the website had no list at all).
- "Standaardweergave" in the phone's settings (synced; the PC had it). The view picked in the
  calendar stays each device's own.

Kept different on purpose: Windows' mini timer with Recent, tray, start at sign-in, automatic
updates, keyboard shortcuts and jump list; Android's widgets, launcher shortcuts, sharing to
Planner, calendars on this phone, Dynamic color and the timer's Live Update; "Dag eindigt om"
(the PC fits its hour rows to the window, the phone keeps a fixed row height); the PC's
"Agenda's opnieuw laden" button (the phone's pull to refresh does it).

Then (Wim: "Enkel na taalwijziging? Hoort dat ook niet bij andere objecten dan?" and "Zorg je dat
alle dialoog bevestiging toast ... juist staan?") confirmations, toasts and undo were made the
same everywhere (spec 4.4): "Ongedaan maken" after saving an event, time slot, task or stopped
time entry on both (`lib/undoEdits.js`, `data/model/UndoEdits.kt`), a red button on every
question before something that can't be put back, no double question before deleting a repeating
event on the phone, the phone asks before importing settings, and the PC now also confirms a
stop, a deleted time entry, a deleted event with guests or in a series and a sent answer. The
watch is left to its own review.

## 2026-12-09: holidays, birthdays, out of office and working location on one line at the date (Wim: "slechts compact tonen")

These took a whole line in the all-day row, or a block, on every day. Wim chose option A of the
mockups: one quiet line at the date with an icon and a name (spec, "Dagregel"), the same on the
PC, the website, the phone, the widgets (icons only, on the title line) and the watch (one short
line). Material's chips are actions, so the labels are supporting text with a leading icon. A whole
day out of office lost its stripes (Wim agreed they weren't needed); some hours away keep them. The
widgets dropped the week number under their date title (Wim); the Week widget's title and the Tijd
widget's week bars keep theirs, because there it names what is shown.

Which calendars count can't be guessed for a holiday calendar subscribed from another service, so
"Compact tonen" is a switch per calendar, on by default for Google's holiday calendars and the
birthdays calendars. It is a new optional key `compact` on `cal.<id>` in the synced settings,
written only where it differs from the default (as `notify: false`); apps that don't know it
ignore it.
## 2026-12-09: quick actions on the phone's notifications (Wim: "Breng alle mogelijke snelle acties voor meldingen in kaart en implementeer ze")

Every reminder on Android gets the buttons that fit it (at most three, Android's limit;
`data/model/QuickActions.kt`, `notify/QuickActionReceiver.kt`):

- Afspraak: Deelnemen (video call link), Route (location, Google Maps directions), Snooze 15 min
  (Wim: 15 minutes). Verjaardag: Snooze 15 min.
- Taak at its planning: Timer starten (project with time tracking), Voltooien, Morgen; at its
  deadline or when overdue: Voltooien, Morgen, Inplannen (opens the task).
- Timer loopt al n uur: Stoppen. The running timer keeps its own Stop; Planner has no pause.

Voltooien keeps the confirmation of spec 4.4: the notification turns into "Taak voltooien?" with
Annuleren / Voltooien. A finished Voltooien or Morgen shows what it did with Ongedaan maken for 10
seconds (a notification needs a little longer than a 6-second snackbar to be read and tapped). The
undo lives in memory only, which is enough for a button that lasts seconds.

No invitation notification (Wim: "Nee das niet nodig"). Not on Windows and the website: Electron
shows notification buttons only on macOS (Windows would need a custom toast and an app protocol
to receive them), and the website's notifications only exist while the page is open. Not in the
watch app's own reminders either: Wim wants the watch polished above all, and the watch already
has Voltooien and Timer starten on its task screen; where Android copies the phone's reminder to
the watch, the buttons come along.
## 2026-12-10: compact calendars with their own icon and order (Wim: "redesign the icons idea from the ground up")

The day line's fixed kinds (holiday, birthday, out of office, working location) are replaced by
compact calendars. Every calendar gets its own settings page (its colour moves there from the
list) with "Compact tonen" and, when on, one of 24 icons. Out of office and working location are
event types of a person's calendar, each with its own switch on that calendar's page, in that
calendar's colour. Settings › Agenda's lists each calendar once: ordinary ones under their
account, compact ones (and the switched-on types) under Compact, whose order is the order of the
icons everywhere. Nothing merges across calendars any more (Wim: two accounts out of office are two
planes); several items of one entry on a day still share its icon. Each place has a fixed number
of icon slots (PC week 5, PC month 4, watch 4, phone week and widgets 3, phone month 2) with "+n" in
the last one when there are more, so a column never grows ragged.

Synced settings get new optional keys, each written only where it differs from the default so
older documents and apps are untouched: `icon`, `away: false` and `location: false` on `cal.<id>`,
and a top-level `compactOrder` (entry keys: a calendar id, or the id with `::away` /
`::location`). Older apps ignore them; an older phone sends the watch its old labels, which the
watch still draws. Widgets can't draw vector icons from code, so the 24 icons are also widget
drawables (`ic_w_c_*`, Material Icons, Apache 2.0); the phone and watch share one key-to-icon map
(`android/shared/.../CompactIcons.kt`).
## 2026-12-10: out of office and working location only where Google has them (Wim: "enkel GSuite accounts hebben deze optie")

Google offers these event types only on primary calendars of some accounts (Google Workspace) and
the Calendar API exposes no flag for it ("only available on primary calendars, and to some Google
Calendar users"). Planner now shows their rows for the account's own primary calendar unless its
address is a personal Gmail one, and for any calendar of which such an event was loaded (so a
colleague's calendar gets them once their out of office shows up). Limit: a personal Google account
with its own domain looks like Workspace and keeps the rows (switching them does nothing there).

## 2026-12-10: Declined events are hidden everywhere

Wim: events you answered No to don't belong in the calendar. Android already left them out
(Agenda.visible, the time grid); the Windows app and the website still drew them and found them in
search. Both now use one rule: an event is hidden when its own attendee entry says "declined", where
"own" is the signed-in account (`self`) or, for another account's calendar you see, the attendee
whose address is that calendar's id. There is no setting to show them again (Google's "Show declined
events" is not copied); answering Ja or Misschien in Google brings them back.

## 2026-12-10: Timer starten from an event or time slot of a project

Wim: "Ik wil tijdsregistraties kunnen starten vanaf elk event dat gekoppeld is aan een project."
Every event whose project tracks time (a slot's own project, the event's Project row, or else its
first open linked task's project) gets "Timer starten" on the PC, the website and the phone. Like a
task's "Timer starten" it opens the new-timer form filled in (project, the event's title or a
slot's first task, that task linked) rather than starting at once, so the opdracht, extra fields
and Toggl's own choices can still be set. The two places that have no form start at once, with the
same rules as ▶ on a task: the watch's appointment screen (Starten, kept to one button) and the
phone's event reminder (Timer starten, after Deelnemen; with a call link, a place and a project
Snooze is the one left out, as Android shows three buttons). Both only for a Notion time database;
a Toggl project is started from the form. Windows and the website keep no reminder buttons (see
2026-12-09).

## 2026-12-10: Meeting notes per project, linked on the Google event

Wim: "per project een meeting database kunnen aanduiden waar ik dan meeting verslagen kan koppelen
of aanmaken". Only Notion (ClickUp has no notes database like it). The settings get an optional
`notes` key on a project, written only once set. The link between an event and its note lives on
your own copy of the Google event (`extendedProperties.private.plannerNote` and
`plannerNoteTitle`), as the event's project already does: guests never see it, every device reads
it without a new synced document field, and nothing is written into the note (a Notion database's
fields differ per workspace). The title is kept with the link so the event shows it without asking
Notion; a renamed note shows its old title until it is linked again. Attendees are filled in only
for guests whose address is a person of the Notion workspace (Notion's people field holds only
those); every guest is listed in the note's body. Same behaviour on the phone, the PC and the
website.
## 2026-12-10: "+" asks what to make on every platform; a month day opens with a click

Issue #245 (Wim: "Create new is all over the place, can't create a task from the calendar view?")
and Wim's question whether the PC's month opens a day like the phone. The PC and the website opened
"+" and a click on a free time straight in the Afspraak form, with Taak hidden in a "Soort" list,
and only a day's number opened it in Maand. Now they work as the phone: "+" in Kalender and a click
or drag on a free time first ask what to make (Afspraak, Tijdslot, Taak, Timer, a row with an icon
each, the day and time above), then open that form; "+" on Taken makes a task and on Tijd a timer
straight away; a click anywhere on a day in Maand (not on an item) opens it, and a tap on the
website's grid on a touch screen works as a click. Kept as it is: on the PC a click on an item in
Maand opens the item (a mouse can hit it; a phone's chips are too small, so a tap there opens the day).

## 2026-12-10: A task taken off the calendar stays off, also when it was linked to a meeting

Issue #244 (Wim, a Notion task): taking the planning away seemed to save, but the task came back
at 14:00–16:00, the time of a meeting it was linked to. After every load both apps planned a linked
task back at its meeting's time when it had no planning, so clearing the planning (here, on another
device, or in Notion itself) never stuck while the link was there; the phone also dropped the link
only after writing Notion. Now a linked task without a planning is not in the meeting and is never
planned back (the link stays until the task is planned elsewhere), and the phone drops the link
first, as the PC and the website already did.

## 2026-12-10: AI testers in this repository, not encrypted

Wim asked for the `mobile-agent-testers` skill (Claude Code agents that use the app like real users
and report with screenshots), with two changes: no encryption of the reports and the PC app tested
too. Built into this repository (`testers/`, `.github/workflows/agent-testers.yml`) instead of a
separate testers repository: the template's own scripts are not used, only its idea, brief and
report format. Reports, screenshots and transcripts are public on the branch `agent-results/<branch>`
(the repository is public); they hold demo data only, never real accounts. The agents run on GitHub's
runners with Wim's Claude subscription (secret `CLAUDE_CODE_OAUTH_TOKEN`); Claude Code is installed
there with npm for the run and is not a dependency of any app. The PC side needed made-up data: a
stand-in for `window.plannerAPI` (`testers/desktop/demo-api.js`) that only the test harness loads,
so the apps and their network rules are unchanged. Score target: 7/10 on average.

## 2026-12-10: Clickable places and an event's own reminders

Wim: "Maak locaties van events ook aanklikbaar (Google maps) en zorg dat je per event custom
herinnering kan instellen die afwijkt van de standaard, zoals in Google agenda." A place opens as a
Google Maps search link (`https://www.google.com/maps/search/?api=1&query=…`) in the browser or the
Maps app, no map in Planner and no new network access (the apps only open a link; a place that is
itself an `https://` link opens that link). On the watch a tap opens the watch's own maps app with a
`geo:` link when it has one (a `<queries>` entry, no permission); without one the place stays plain
text, as the watch never asks the phone to open things. The reminders are Google's own
(`reminders.useDefault` / `overrides`), so they sync with Google Calendar; Planner edits only popup
reminders and keeps e-mail ones. Presets only (as Google's quick choices), no free number field, to
keep the form short on both platforms; a reminder set elsewhere with another number shows with its
own name. Not on time slots (they remind through their tasks) nor on the watch (kept simple).
## 2026-12-11: Android screens pass lambdas, never references to their own functions

Taking the planning off a Notion task in the task screen did nothing (issue #244, still there in
v1.51.1): "Opslaan" ran the save of the moment the screen had loaded, when nothing was changed yet,
so the dialog closed without writing and without a message. The cause was `onConfirm = ::save`. A
Kotlin reference to a function inside a composable counts as equal to every earlier one, whatever
values it holds, so Compose kept the first one. Screens now pass `{ save() }`, and
`LocalFunctionReferenceRuleTest` fails on any new bare `::name` in `ui/`. The PC and the website were
not affected (React reads the current state on every click).

## 2026-12-11: The PC's and website's "Nieuw" keeps its tabs; the phone's toast sits above "+"

Wim: "We used to have a tabbed interface for this on desktop ... Where did it go?" PR #246 (issue
#245) made the PC's and website's "+" and a click on a free time first ask what to make in a list,
as the phone's "Nieuw" sheet, and dropped the tabs at the top of the panel. The tabs are back:
"Nieuw" shows Afspraak, Tijdslot, Taak and Timer as tabs and opens on Afspraak (on Taken on Taak,
on Tijd on Timer); a click or drag on a free time opens it with that time filled in. A mouse
reaches every tab in one click, so asking first only added a step there. Deliberate difference:
the phone keeps its "+" menu and "Nieuw" sheet. Kept from #246: the month day opens with a click
and the website's grid takes a tap as a click.

Wim, the same morning: with the tabs and the top bar's "+" opening on the tab of the screen shown,
Taken's own "+" and Tijd's ▶ in their bars were a second way to do the same, so they are gone (the
mini timer, which has no top bar, keeps its "Nieuwe timer"). And a right-click on a free spot makes
something there in every calendar view but Planning: on a free time "Nieuw" at that time, on the
all-day row for that whole day, on a day in Maand on that day. A desktop way to do what a tap on a
free time does on the phone.

Issue #255: on the phone's Kalender a toast ("… staat terug in Taken", Ongedaan maken) showed in the
middle of the month. The Taken sheet's scaffold already puts toasts on the sheet's top edge, and the
lift that keeps them above "+" counted the sheet's peek a second time. Now only the part above the
peek is added, so the toast sits just above "+".

## 2026-12-11: Completed tasks leave their time slot in the calendar, but stay in the slot

Wim: a completed task no longer belongs in a time slot in the calendar views, but it may stay in the
slot's detail panel, marked as completed. So a slot draws only its open tasks on every view and
platform (the widgets and the watch take the phone's), and its description keeps the completed ones
after the open ones. Planner does not load completed tasks by default, so a task of the slot that is
not among the loaded open tasks counts as completed and shows with the title the description has for
it. Before, the PC and website drew such a task as "Onbekende taak" and the phone dropped it from the
description at the next save of the slot. A task whose source failed to load also shows as completed
in the panel until it loads again; it is never removed from the slot.

## 2026-12-11: A timer that starts opens its own panel

Wim: "Bij het starten van een timer altijd het paneel daarvoor openen". ▶ on a task, on a Recent
entry or a Tijd card started a timer without showing anything but the timer chip, and the new-timer
form just closed. Now every start, on the phone, the PC and the website, Notion and Toggl alike,
opens the running timer's own panel (the phone's entry screen), where the description, task and
fields are filled in while it runs. The timer still starts at the click: opening the new-timer form
first would have added a step to every ▶ and moved the start time.

## 2026-12-11 — One task order everywhere: deadline, then planning

Wim asked for the slot's "Taak toevoegen" list, and every task list, to sort on deadline and then
planning. Until now each list had its own order: Taken by deadline (Zonder deadline by planning),
Per project by whichever of deadline and planning came first, the "Taak toevoegen" pickers and the
timer's task by title. One rule now serves them all, in `windows/src/lib/taskOrder.js` and
Android's `TaskOrder` (the watch and widgets get Taken's groups from the phone): deadline, then
planning, undated last, then title; Taken's deadline groups put the project's place in Settings
before the title. Claude's `list_tasks` on the worker follows it too.

## 2026-12-11: Holding a day in the month makes something; items don't move there

Wim: "Month view on mobile: long press should not move items, it doesn't make sense in this view.
Instead, long press on a day should create new event." Holding an item in the phone's month lifted
it to drag to another day, which was easy to start by mistake on small chips and added little next
to Dag, 3 dagen and Week. Now holding a day in the month (on an empty spot or on an item) starts a
new item for that whole day, the same choice as a tap on the all-day row (Afspraak or Taak for the
whole day). For parity the PC and the website do the same: holding the mouse button or a finger
half a second on a day starts it (`lib/longPress.js`), and a task chip in Maand no longer drags.
Kept: a task dragged from the task list can still be dropped on a day in the month, and a click or
tap on a day still opens it.

## 2026-12-11: Ticking off a Notion task uses the database's chosen done status

Wim's "Mark as done" set Notion tasks to "On hold": his task databases put "On hold" before "Gereed"
in the Complete group, and Planner took the first option of that group. A first fix (PR 262) guessed
from names and colours; Wim called that a bad workaround. Now each Notion source has "Status bij
voltooien" (`doneStatus` in the synced settings, phone and PC/website): one of the Complete group's
statuses. With one status in the group no choice is needed; with several and none chosen, ticking
off asks once and keeps the answer. Notifications and the watch can't ask, so they point to the
app. Older app versions ignore the new key (and drop it when they save that project). The undo puts
the old status back as before; Planner writes no other task status itself.

## 2026-12-11: The website can be installed, with the same four shortcuts

UX run (Wim: "launcher / systray shortcuts etc., cover all aspects"). The phone has launcher
shortcuts and Windows a jump list and tray menu, but the website had no app manifest, so it could
not be installed with shortcuts. `web/public/manifest.webmanifest` now names the app, its icons and
colour and the same four shortcuts in the same order (Taken, Timer starten, Nieuwe afspraak, Nieuwe
taak). Each opens `/?open=<action>`; `platform/web.js` hands the action to the store once, like the
jump list's `--open=`, and takes it out of the address. A manifest has one language, so the
shortcut names are Dutch. No service worker and no offline cache: nothing new is stored or sent.

## 2026-12-12: Shortcuts and notifications use the app's language (Android)

The phone's launcher shortcuts, reminders, the timer notification and the answers of a
notification's buttons now use the language chosen in Weergave, as the screens and widgets
already did (`notify/AppLocale.kt`). They used the phone's language, so an English phone showed
"New task" next to a Dutch app. Seen in the emulator's widget gallery during the UX run.

## 2026-12-12: Calendars stay under their account; Volgorde orders them across accounts

Wim found it illogical that compact calendars had left their account for a Compact section of
their own (2026-12-10). He chose, from mockups, an edit mode: Settings › Agenda's lists every
calendar under its Google account again (compact ones with their icon and "Compact"), and a
**Volgorde** button opens one list over all accounts with two parts, Agenda's and Compact. The
ordinary calendars' order is new and is used wherever calendars are listed or chosen (Settings,
the calendar filter, the calendar of a new event, time slots, imports, widgets); the Compact order
stays the icon order. Synced settings get one new optional top-level key, `calOrder` (calendar
ids), written only once the user has ordered the list, so older documents and apps are untouched
(older apps ignore it). Without an order, own calendars come before shared ones, as Settings
already showed them; the separate "Mijn agenda's" / "Andere agenda's" headings in Settings are
gone, because the user's order now decides and the read-only and free/busy marks still show.
The phone drags rows by their handle (as a slot's tasks); the PC and website keep up/down buttons,
which also work with the keyboard and a screen reader.

## 2026-12-12: Task forms in cards, deadline labels coloured by the time left

Wim chose this from mockups (project files task-dates/, images 1–5 and 9). A task's form had one
"Wanneer" block mixing the deadline and the planning, with the status further down among the
properties. Now the status is a menu button beside the project under the title, the deadline and
the planning each have their own card with a heading, and every other property sits in one
"Eigenschappen" card with a lock on what Planner can't change. The deadline's label is coloured in
three steps (late, today or tomorrow, later), checked against Material 3 and the ui-ux-pro-max
rules: colour never alone (words and a filled or outlined flag say the same), only the label
coloured, and the today/tomorrow orange is a fixed colour because Material 3 has no warning role
and dynamic colour would turn it into any hue. The status button is neutral with only a coloured
dot, so a green or red status can't be read as a deadline colour. Same logic on both apps
(`lib/deadlineLabel.js`, `lib/statusColor.js`; Android `DeadlineLabel`, `StatusColor`).


## 2026-12-12: A dot instead of "+n" when compact icons don't fit

Wim found hidden compact icons invisible in practice, mostly in the phone's month, which had no
room for "+n" and silently showed the first two. Where icons show without names (phone and PC
week and month, the website, widgets, the watch), every place now fills its slots with icons and
puts a 4dp dot after them when there are more. The dot is far narrower than "+n", so often one
more icon fits, and it keeps numbers away from icons as chosen on 2026-12-09. Where even the dot
doesn't fit after the icons, the last icon makes room for it, so the phone month shows one icon and
the dot. Mockups in the project files (compact-overflow/); Wim chose this over a badge on the last
icon.

## 2026-12-12: Events, slots and timers follow the task form

Wim approved the same pattern for the other items (project files task-dates/, images 6 and 7):
one state under the title (an invitation's answer as a button instead of three chips lower down,
a slot's progress, a running timer's time), the date and time first without a heading (never
"Wanneer"), then cards with headings. A running timer's main button on the phone is now Stoppen,
as it already was on the PC: the entry saves itself while it runs, so Opslaan did nothing there.

## 2026-12-12: ClickUp details in the task form, read-only

Wim approved image 8 of the task-dates mockups. A ClickUp task's form now reads the task once with
its markdown description and subtasks (`GET task/{id}`, the same ClickUp API already allowed) and
shows its priority, tags, start date, time estimate, description, checklists, subtasks and
attachments, all read-only for now. The priority uses a bars icon so it can't be confused with the
deadline's flag, and only its icon is tinted, like the status. The description goes through the
same line model as a Notion page's text, so both look the same. Nothing is stored: the details are
read each time the form opens. Same logic on both apps (`lib/clickupDetails.js`, Android
`ClickUpDetails`).

## 2026-12-12: Deadline picks write day and time at once; label beside the date; status first

Wim found on the phone that a changed Notion deadline (one with a time) came back with the old day.
The day-and-time picker called two callbacks one after the other, and each rebuilt the whole
deadline from what the screen held before the pick, so the time's write put the old day back. Since
2026-12-05 (one picker for day and time). Now one call carries both (`NewKinds.pickedDeadline`,
tested). The PC keeps day and time as separate fields of one draft, so it never had this. In the
same change, at Wim's request: the deadline's label sits at the end of the date row instead of in a
row of its own (and only when late, today or tomorrow), and the status button comes before the
project on both apps.

## 2026-12-12: "Echte uren" renamed to "Google Tasks (geavanceerd)"

Wim asked to call the option by its settings name everywhere. The account row, the connected
heading and the disconnect question now say "Google Tasks (geavanceerd)" (and the same title in
every language: advanced, erweitert, avancé, avanzado, avanzato) instead of "Echte uren" / "real
times". Only the text changed: the string keys, the server's `/gtasktimes/` addresses and the stored
data stay as they were.

## 2026-12-12 · A live preview instead of help text on a calendar's page

Wim asked to remove the two help lines on a calendar's settings page ("Items met een uur blijven
gewoon in het rooster" and "Uit: afwezig wordt een gestreept blok, …") and chose a live sample day
(option A of the mockups) over a collapsible help block. The sample follows the switches at once,
so it shows the consequence without words. It uses made-up items (Teamdag, Thuis, Overleg,
Afwezig), not the user's events, so it looks the same for every calendar.

## 2026-12-12: Watch reminders without the phone

Wim asked for the watch's notifications to work when the phone is not connected. Until now each
reminder was sent from the phone at its time, so a watch out of reach got nothing. Now the phone
also puts the coming four days' reminders (at most 64, with the words their notification shows)
on the Data Layer as an item of their own (`/planner/reminders`, apart from the snapshot so that
stays small). The watch sets an alarm for each (exact when Android allows it, so the watch asks
for the same `SCHEDULE_EXACT_ALARM` as the phone, and `RECEIVE_BOOT_COMPLETED` to set them again
after a restart) and writes back which ones it has (`/planner/scheduled`). At its time the phone
reads its own copy of that list, which works without a connection, and keeps its notification
local only when the watch has the reminder, so Android doesn't copy it to the watch later. When
the phone is in reach both copies arrive; the watch shows the first and leaves the other out
(`ReminderRules`, within 10 minutes; a snooze 15 minutes later shows). Rejected: deciding from the
watch's capability alone, since that can't tell a watch that has the reminder from one that just
came back; and relying on Android's notification bridging, which only delivers when connected.
What the watch can't know while away (an event moved or added on another device) shows as it was
last sent; the phone fixes it at the next connection.

## 2026-12-14: Two notification bundles instead of four

Bundled reminders on Android 16 and 17 sometimes showed the Planner app icon instead of the
calendar or task icon (Wim). Android takes apart an app's groups once three or more of them hold
only one or two notifications each, cancels their summaries and puts everything in a bundle of its
own, which shows the app icon; it doesn't take a summary back until that group's notifications are
gone. Planner had four groups (events, birthdays, tasks, long-running timer), so one of each was
enough. Now there are two: the calendar (events and birthdays, calendar icon) and tasks (planning,
deadline and the long-running timer, check icon). Each notification keeps its own icon; only the
bundle header is shared. The summary is also posted before its notification instead of after, so a
reminder never arrives in a group without one, and every new bundle gets a group key and summary
tag of its own (`planner.tasks:<time>`): Android remembers a summary it took away by its id and tag
and silently drops it whenever the app posts it again. The emulator job "Notifications on Android 17"
checks both cases.

## 2026-12-14: Routines are stored in the person's own Notion
Routines (medication, vitamins, plants, a backup) and their log live in two Notion databases the
person chooses or lets Planner make (Instellingen › Routines), not on Planner's server (Wim,
2026-12-14: no Cloudflare free-plan write limits over time, no lock-in). The synced settings only
name the two databases (`routines`). One log page per moment done, skipped or planned; a
"X keer per dag/week/maand" routine keeps one log page per day with a count (Wim approved).
Missed moments are worked out, never stored. Property and option names are fixed Dutch names, so
every app reads the same databases whatever its language. Rejected: Cloudflare KV documents (the
first plan), and a Project field on a routine (Wim: skip for now).

## 2026-12-14: Filter on the watch, set on the watch

Wim asked for filters on the watch "like we already have for widgets on phone". A first proposal
put the choice in the phone's Settings; Wim asked "Why not only on the watch?", so the switches are
on the watch (a Filter button at the foot of Kalender and Taken). The phone still does the
filtering: the watch puts its choice on the Data Layer (`/planner/filter`) and the phone leaves
those calendars and projects out before it builds the snapshot, because the snapshot holds a fixed
number of tasks and hidden ones would take their places. The same rules as a widget's choice
(`WidgetScope`), except that the running timer always stays.

## 2026-12-14: One icon set for routines and compact calendars

Wim asked for a large, searchable icon collection, also for compact calendars. One catalog
(`windows/scripts/icon-catalog.tsv`, about 280 icons) names each icon's Material outlined icon
(Android, from material-icons-extended, already a dependency) and Fluent icon (Windows/web, from
@fluentui/react-icons, already a dependency) and its search terms in the six languages. A small
generator (`windows/scripts/gen-icons.mjs`, `npm run icons`) writes `lib/iconCatalog.js`,
`components/iconSet.jsx`, `IconSet.kt` and `IconCatalog.kt`; a test fails when they are out of
date. Widgets now draw compact calendars' icons as bitmaps from the same Material icons, so the
24 `ic_w_c_*` drawables are gone. The picker's "Recent" from the mockup became "In gebruik" (the
icons already used), so nothing new is stored on a device and every device shows the same.


## 2026-12-14: "X keer per …" routines remind only when behind

Wim asked for reminders on count routines. They get one reminder per period, on its last day at a
time you pick (default 20:00), and only when the target isn't met yet, so a routine that is on track
stays quiet. The time is stored as the routine's only time in the Notion "Tijden" property, so no
new property is needed. On the phone the notification has +1 and Later (no Overslaan: a count has
no single moment to skip).

## 2026-12-14: Routines behave as tasks

Wim found that a tap on a routine next to the calendar opened a planning sheet while a tap on a
task opened its details. Now a tap on a routine anywhere (calendar, side panel, Routines tab,
widget, notification, watch) opens its details, which start with a Planning card as a task's; the
calendar moment's Gedaan / Overslaan / Uit de kalender moved into that card and the moment menu,
the Inplannen… panel and the phone's moment sheet are gone. Quick planning without dragging is a
calendar button on every task and routine card next to the calendar. Taken | Routines there is a
segmented button instead of tabs, and the Routines side got the app's empty, loading and error
states. Rule for new features: check every interaction against the closest existing feature
(tasks) on every platform before merging.


## 2026-12-14: Widgets in one column

Wim: "I'd like to remove two column from widgets". Planning no longer runs on into a second column
from 260dp wide: it is one list that scrolls at every width. Agenda en taken keeps the agenda and
the due tasks side by side from 260dp, but each column now scrolls on its own instead of showing
only what fits (Wim: "Put agenda en taken back, and make the columns scrollable"). No setting,
data, host or dependency changes.

## 2026-12-14: Health Connect for routines (Android)

Wim approved linking routines to Android Health Connect ("Automatisch afvinken", mockups 24/25) and
the new dependency `androidx.health.connect:connect-client` 1.1.0, Google's official and only
client for Health Connect (Jetpack, maintained by Google, stable). It brings Guava with it. Planner
only reads (`READ_EXERCISE`, `READ_STEPS`, `READ_HYDRATION`, `READ_MINDFULNESS`, `READ_SLEEP`,
`READ_HEALTH_DATA_IN_BACKGROUND`), asked per kind when a routine is linked; nothing is written to
Health Connect and nothing from it goes to the Planner server (`PRIVACY.md`). Mindfulness sessions
are still an experimental API in 1.1.0 (`ExperimentalMindfulnessSessionApi`) and are offered only
where Health Connect has the feature. Background reading uses the existing refresh job (every 15
minutes), not a new service. The link is stored in an optional Notion column `Health Connect` (rich
text) of the routines database, and the counted record ids in an optional column of the same name in
the log; both are added with a database update the first time they are needed, so existing
databases keep working and are never refused for lacking them. What counted is also kept on the
phone (device-only, account-bound `hc_ledger`, 7 days) so an undone tick never counts again.
Publishing needs Google Play's health apps declaration in the Play Console (Wim).

## 2026-12-14: questions follow Material's dialog (Wim: "is de popup voor het verwijderen van een reeks material 3 proof?")

A review of every question on the phone, the watch, the PC and the website against Material 3's
dialog guidance. The "Deze afspraak / Deze en volgende / Alle afspraken" question was not: on the
phone it was a column of three text buttons with Annuleren under them and the same headline
("Terugkerende afspraak") for editing and deleting; on the PC three buttons in a row; and on
neither had deleting a red button, which spec 4.4 asks for before something that can't be put
back. It is now Material's dialog with a list of choices on both, as Google Calendar asks it: the
headline names the action, a radio list starting at "Deze afspraak", Annuleren and one answer
(Verwijderen in the error colour, else OK). The PC's Voltooien question that picks a Notion status
used a button per status; it now uses the same radio list as the phone. Deleting an event with
guests asked two questions on the phone (delete? then tell the guests?) and could not tell them at
all on the PC. Both now ask one question with a "Gasten mailen" checkbox, off at first (Wim: guests
should still be notifiable); when it is on, Google emails them the cancellation. The other questions
already matched (headline, supporting text, text buttons on the right with the answer last, red for
what can't be put back; the watch uses Wear Material 3's own dialog). The desktop keeps its Fluent 2
look (see Windows app section of docs/design.md) with the same structure. No data, network or
dependency changes.

## 2026-12-14: Routines in the MCP server reuse the apps' rules

- **What:** the MCP server's routines tools (`worker/src/mcproutines.js`) import
  `windows/src/lib/routines.js` and `routineNames.js` (pure modules, bundled by wrangler) instead
  of a copy, so ticking off, supply and planning follow exactly the apps' rules. They compute with
  a Date that holds the person's wall time (their main calendar's time zone).
- **Also:** "Blijven herinneren" repeats every 30 minutes for the rest of the day, until the
  routine's next open moment takes over (Wim), instead of every 10 minutes for an hour.

## 2026-12-14 Summary on top of Routines, Taken and Tijd ("Overzicht bovenaan")

Wim asked for overall numbers for routines, tasks and time in one shared look, and rejected a
separate statistics screen: the summary is the first row of each tab's list and follows that tab's
filter and period (Routines get a period in their filter for it). Notion keeps no done time, so a
done Notion task counts at its deadline, else at its last edit (Wim: "an estimate based on the
deadline"); ClickUp's `date_done` and Google's `completed` are exact. The comparison stops at the
same point of the previous period, so a week that just began isn't "less" than a whole one. The
done-task reads go to the same hosts (Notion, ClickUp, Google Tasks); one new synced setting,
`showStats` (default on, older apps ignore it). Category colours for the rings are left to the
routine categories work; until then the rings are grey.

## 2026-12-14: Planned routines are Google Calendar events; settings grouped like the tabs

- **What:** planning a routine now creates an event in a Google Calendar chosen per routine
  category (`settings.routines.cats`: calendar, busy/free, colour, duration), as time slots and
  tasks do; "Altijd inplannen" is a recurring series. Events are tagged with the routine id in
  private extended properties and have no Google reminders. Log pages Ingepland from before keep
  working.
- **Why:** Wim reversed the earlier "never in Google Calendar" choice: routine moments should take
  real room in the calendar, busy or free, like everything else he plans. Categories act as light
  projects, so no per-routine calendar is stored (same as tasks and slots).
- **Health Connect history:** the Android app may ask for `READ_HEALTH_DATA_HISTORY` to read up to
  120 days back once per linked routine (else Health Connect's 30 days). Read-only, same data
  kinds as before (PRIVACY.md).
- **Settings:** grouped in the order of the main tabs with a page per project; Kalender, Taken and
  Tijd link to a project's section. No data or synced-format change beyond `routines.cats`.
## 2026-12-14: reminders of the same moment combined per project and routine category

- **What:** tasks of the same project and routines of the same category that remind at the same
  moment come as one notification ("3 taken · Werk", the names under it) on the phone, the watch,
  Windows and the website, with buttons for all of them on Android (Alles voltooien / Morgen;
  Alles gedaan / Later / Alles overslaan). Wim asked for it.
- **Why not Android's notification groups per project or category:** Android 16 and later take an
  app's groups apart from three small ones on (see the 2026-12-14 two-groups decision in
  `NotifyGroups`), so Planner keeps its two bundles and makes the combined reminder one
  notification itself. Its id is `grp:<t|r>:<moment>:<group>`, so it keeps its id when one part
  goes, and a shown one marks its parts as shown (none of them comes late on its own).
- **Routine notification settings:** "Melding bij routines", "Melding bij bijna op" and one switch
  per category, in the synced `notify` (`routines`, `routineSupply`, `routinesMuted`), like the
  other notification settings: the same on every device, only the system's own on/off per device.

## 2026-12-14: "Blijven herinneren" replaces its earlier notification

- **What:** each repeat of a routine's reminder (every 30 minutes) takes away the earlier
  notification of the same routine moment, on the phone, the watch, Windows and the website, so
  they no longer pile up (Wim had two dozen open). A combined notification (several routines of a
  category at the same moment) goes only when the new one covers every routine in it, so another
  routine's reminder is never lost. Rules: `ReminderRules.replaces` (Android, shared with the watch)
  and `replacedNotifications` in `windows/src/lib/notify.js`.
- **How:** Android and Wear OS keep the reminder ids in the notification's extras; Windows keeps the
  newest 50 notifications in the main process and closes the replaced one (also from the Action
  Center), the website closes its own. Notifications shown before this version have no ids and stay.
- **Also:** routine reminders have their own Android notification channel "Routines" and the
  Routines tab's Repeat icon in the status bar, on the phone and the watch (Wim). They stay in the
  tasks bundle: no third Android group (see the two-groups decision). Windows and the website show
  the app icon for every notification, as before.

## 2026-12-14: Settings pages hold their own settings, per project in place

- **What:** Tijdsloten (new, under Kalender), Takenbronnen and Tijdregistratie show every project
  with that part of its settings on the page itself, changed in place, instead of a list of
  projects that opened the project's page scrolled to a section. The calendar's own settings
  (week start, default view, hours) moved from Weergave to a new Kalenderweergave page, and the two
  time registration switches from Weergave to Tijdregistratie. Phone and PC/web alike.
- **Why:** Wim found the jump into a project's page "terrible UX", and Weergave still held time and
  calendar settings after the regroup. No synced-format change.

## 2026-12-14: A project's parts are pages of their own; Settings keeps its place on back

- **What:** replaces the in-place lists of the previous entry. Each project's Tijdsloten,
  Takenbronnen and Tijdregistratie is one page, linked from the project's page and from the
  project's row on Kalender › Tijdsloten, Taken › Takenbronnen and Tijd › Tijdregistratie. On the
  phone a project now opens as a settings page (saved at once) instead of a form with Opslaan;
  a new project keeps the form. Back returns to where each page was scrolled to, at every depth
  (Android `PageScroll`, PC/web `lib/settingsNav.js`).
- **Why:** Wim's idea: one editor per thing, reachable from both places, no repeated blocks on one
  long page; and back lost the scroll position.

## 2026-12-14: One design for the tops of Taken, Routines and Tijd

- **What:** every tab has the same two rows of buttons: the period (Deze week / Deze maand / Alle)
  and the scope (Niet ingepland / Alle on Taken and Routines, Niet gefactureerd / Alle on Tijd).
  The filters hold the same settings, with one period list everywhere (Vandaag, Vorige week, Deze
  week, Volgende week, Deze maand, Aangepast, Alle; Taken also Achterstallig and Zonder datum).
  The summary on top sums up exactly the list under it in one design (period line that opens the
  filter, big number, detail line, bar and legend, bottom line), with no rings. Tijd's separate
  total went, and time shows in the app's duration format. The Routines list beside the calendar
  lost its own Niet ingepland / Alle buttons, as Taken's there has none; the tab's choice applies.
  The phone's Taken title lost its count of open tasks: no tab title has one, the summary gives it
  (the calendar sheet's Taken title keeps it, as that list has no summary).
- **Why:** Wim found the three tops inconsistent ("quick filter = filter", "it just looks at the
  selected period", "make all the default"). The scopes and periods are device-only view choices;
  no synced-format change. "Gefactureerde registraties tonen" became the Niet gefactureerd / Alle
  scope (the same device key, `timeInvoiced`).

## 2026-12-14: Routines sorted by hand, one Volgorde page for calendars, projects and routines

- **What:** routines and their categories get a manual order, set on a Volgorde page under
  Instellingen › Routines. Projecten lost its up/down buttons on each row and got the same
  Volgorde button and page as Agenda's, so all three sort the same way (PC/web: up/down buttons;
  phone: drag handles). Grouped per category, the routines move within their category.
- **Where it is kept:** two new optional top-level keys in the synced settings, `routineOrder`
  (routine ids) and `routineCatOrder` (category names), written only once used, like `calOrder`.
  Not a Notion column: an order changes many rows at once, and Notion writes are slow and limited;
  the settings document already syncs to every device and the worker.
- **Why:** Wim asked to sort routines himself and for one sorting UI for calendars, projects and
  routines.

## 2026-12-14: Planned routines look like planned tasks; icons in the category colour; several moments per Planning card

- **What:** a planned routine in the calendar (grid, all-day row, month, Planning list, widgets)
  is drawn as a planned task, with its category's colour where a task has its project's and the
  routine's icon where a task has the task icon. A routine's icon takes its category's colour
  everywhere (phone, PC/web, widgets, watch; the watch gets the colour in `WatchRoutine.color`).
  A routine's Planning card lists every moment planned from today, each editable and removable,
  with Moment toevoegen; Opslaan applies the differences (`planChanges`, twins in both apps).
  Reminders keep the app's notification colour, as task reminders do.
- **Why:** Wim found the rounded routine pills out of place, wanted the category colour on the
  icons, and could not plan an "X keer per …" routine more than once from its details.

## 2026-12-14: Dragging in Planning works as in Dag and Week

- **What:** in the Planning list (phone, PC and website) tasks, routine moments and events you
  may move are dragged as in Dag and Week: onto another day, onto a slot or meeting card (at the
  row under the pointer; their own tasks drag out), back to Taken or Routines. The phone's
  Planning took no drops at all before; the PC's planned every dropped task for the whole day and
  its events and slot tasks didn't drag. Held near the top or bottom, the list scrolls on.
- **Why a day keeps the time:** Planning has no hours to drop on. A task, routine or event planned
  at a time keeps that time of day on the new day (a timed event already did); one without a time
  gets the whole day, as in Maand. Rules: `keepTimeOnDay` (Windows `lib/planning.js`, Android
  `Planning.keepTimeOnDay`), the new Android hit `DropHit.Day`.

## 2026-12-14: no empty "Taken" summary after a notification button

- **What:** Alles gedaan on a combined routine reminder (or any button that takes the last
  notification of a bundle away) briefly left the bundle's empty summary ("Taken", task icon)
  until Android removed it. Planner now takes the summary away together with the last notification
  (`NotifyGroups.summariesLeft`); the next reminder starts a new bundle key, so Android never drops
  it. A bundle with only routines in it gets the Routines summary (channel, icon and name) instead of
  Taken (`NotifyGroups.routinesOnly`); still one tasks bundle, no third group (Wim).


## 2026-12-14: App-wide consistency audit

- **What:** Wim asked for a full UX/UI audit of every tab on every platform. Fixed on phone, PC and
  website: every choice of two or three options (Bezet / Beschikbaar in a project's Tijdsloten and a
  routine category, the routine's own planning, Per dag / week / maand, Waarschuwen, "De datum is",
  24 / 12 uur) is now connected buttons or a segmented control, as the UI rules already said, and a
  rule test on each app keeps it so; a routine's panel on the PC shows its category with its colour,
  as a task's project and as the phone already did; labels that were question words ("Hoe vaak",
  "Wie", "Wat telt", "Wat Planner mag lezen") name their field; help text no longer says where
  routines are kept, and "Altijd inplannen" no longer says "alleen in Planner" (they are Google
  Calendar events since the routines-in-Calendar change); Taken's groups on the PC and website show
  their number of tasks, as on the phone; a routine row's hover covers the whole row.
- **Why:** Wim kept finding these himself. Checked against `docs/ui-rules.md` screen by screen.

## 2026-12-14: The calendar's views as a row of buttons on a phone

- **What:** on an Android phone and the website under 600 px, Dag, 3 dagen, Week, Maand and
  Planning are a full-width connected button group under the top bar instead of a menu behind an
  icon. It slides away while the Taken sheet (website: dock) is open. Vandaag stays a top-bar icon:
  it is an action, not a view. When the labels don't all fit (German "Terminübersicht", Italian),
  only the chosen view keeps its label and the others show their icon.
- **Why not a floating toolbar at the bottom:** Wim asked for a mockup of an M3 Expressive
  floating toolbar with the FAB beside it (`/floating-toolbar/` in the project files). Stacked
  with the Taken sheet's peek and the navigation bar it took too much room, and Material advises
  against a toolbar next to a navigation bar; Wim chose the row at the top.

## 2026-12-14: vertical zoom of the hour grid, without a zoom button

- **What:** Dag, 3 dagen and Week zoom in height: a pinch on the phone, Ctrl + scroll or a trackpad
  pinch on the PC and website (and a two-finger pinch on a touch screen there). One level for the
  three views, per device (Android `grid_zoom` in the device DataStore, the PC's device storage
  `gridZoom`), never synced. Limits and the scroll that keeps the time under the fingers are shared
  rules (`GridZoom.kt` / `lib/gridZoom.js`).
- **Why no button:** as Google Calendar, the gesture is the control (Wim agreed). Neither app has a
  ⋮ menu, so "Reset zoom" is a small button that only appears while zoomed, beside the views: at
  the end of the phone's view row, beside the view switch on the PC, website and a wide Android
  screen.

## 2026-12-15: Full UX/UI audit before the release

- **What:** one audit of the whole app (phone, PC, website, widgets' texts, server) with the
  skills full-audit, visual-ux-development, material-design-3-ui, design-critique,
  accessibility-review, antislop-ui, antislop-human, ux-copy and menselijk-schrijven. Fixed: texts
  in six languages (English left in Dutch, question headings in onboarding, the shared wording
  table, help text about storage, one word per idea, lowercase "vandaag/morgen" in rows); scroll
  behaviour (one header on Taken/Routines/Tijd that scrolls away and comes back, extended FABs,
  all-day row capped at three lines, sticky headings, fixed sheet buttons, the narrow website's
  bars); Taken/Routines/Tijd fold, count and filter alike; the summary ignores the scope and the
  filter button moved to the list's row (Wim, 2026-12-15); PC layout at 600-899 px, narrow Week
  titles, slot panel, search order, filled red delete buttons; bugs (routines planned in Google
  hidden from "Niet ingepland" on the PC too, series never written from the offline copy, a moment
  ending before it starts refused on the phone, routine saves in order, names sorted with a
  collator on the phone, read-only or day-only tasks not dropped into slots from Planning, pinch
  zoom saved when a drag interrupts it); server: Notion's webhook code can't be replaced and is not
  shown once `NOTION_WEBHOOK_SECRET` is set.
- **Not changed:** the task "Taak voltooien?" question (Wim's decision of 2026-12-06), the PC task
  card's project bar (`design.md`), the Windows auto-update signing, rate limits and the other low
  security notes (`docs/audit/` of this branch's PR).

## 2026-12-15: No main tabs, one list with the calendar, weekly goal per project

- **What:** the main tabs (Kalender, Taken, Routines, Tijd) are gone on the phone, the PC and the
  website. The calendar always shows and one list goes with it, Taken | Tijd | Routines, in three
  sizes (shut, short, full). The order Taken, Tijd, Routines holds everywhere: the list, "+"
  (Afspraak, Tijdslot, Taak, Timer, Routine), settings, the watch's pages. A project gets
  **Weekdoel** (hours per week) with "te presteren" and "in te plannen". Rules in
  `planner-spec.md`, section 6.
- **Why:** Wim's design of 2026-12-15 (mockups in the project files, `week-goal/`): the list under
  the calendar and the tab did the same work twice; one list that grows keeps planning (drag to
  the calendar) and managing (the board) in one place.
- **Synced data:** `weekGoal` (a number, hours) is a new optional field of a project in the synced
  settings, approved by Wim on 2026-12-15. Older versions ignore it and keep it when they save.
  Nothing new is stored on the server and no network access was added, so `PRIVACY.md` is unchanged.
- **Device state:** the chosen list and its size are kept per device (Windows `side`,
  `sideClosed`, `main`; Android `side_list`, `sheet_open`, never synced, never backed up).
- **Scope is a filter:** Niet ingepland / Niet gefactureerd left the rows above the lists and live
  in the filter panel only; they now count as a filter (dot, Wissen). This replaces "two rows of
  buttons on every tab" (2026-12-14) and "a view choice, no filter mark".
- **Deliberate differences:** a wide Android screen has two sizes (panel and full), no icon strip.
  On the phone the step from short to full is a tap (the chosen button or the arrow), not a
  continuous drag, because the full list is its own screen with its own scrolling header.
  The phone's full list has no settings button; settings is with the calendar. The watch shows no
  weekly goal. Dragging a project onto the phone's month or a whole day opens the form.
- **Other apps:** nothing here goes to the template.

## 2026-12-15: Time slot calendar mandatory, weekly goal in the slot form

- **Mandatory slot calendar** (Wim: "We kunnen dat ook gewoon verplicht maken"): the project
  setting "Agenda voor tijdsloten" has no "Geen" any more. A project without a choice uses the main
  Google account's own calendar; the apps save it on the project when its first slot is made. This
  reverses "no default, a new project has none" of 2026-12-08. No change to the format of the
  synced settings: `slotCal` is the same key, only filled in earlier.
- **Slot form:** "Weekdoel: daarna nog … in te plannen" under the times of a new time slot, for a
  project with a weekly goal (the line the 2026-12-15 navigation entry listed as not built).
- **"+" keeps Tijdslot** (Wim, after weighing taking it out): "+" makes every new item that can
  stand in the calendar; the plan button and dragging place what already exists.
- **Other apps:** nothing here goes to the template.

## 2026-12-15: Structure of time slots and the planning document

Wim approved the recommendations of the structure analysis (2026-12-15). Built on phone and
PC/website alike:
- **Slot project by id:** every slot Planner makes or changes carries its project's id as the
  private extended property `plannerProject` (the key events with a project already use). The
  `Project:` line in the description stays, for people and older apps. A renamed project keeps its
  slots; a `Project:` line no project has is no longer guessed from the calendar.
- **Tasks in a slot on PC/web like on the phone:** a slot task shows only while it is planned on the
  slot's day; one planned at another time that day follows the slot once per session (toast
  "{n} taken mee verplaatst"). Before, PC/web showed such a task twice.
- **Pruning the planning document:** after a load where every task source answered, `plans` of
  tasks no longer loaded whose planning ended more than 90 days ago are dropped, so the synced
  document stays under its 256 KB limit. This changes what the planning document keeps (approved
  with the recommendations); its format is unchanged.
- **One way to recognise events per platform:** `eventKind` / `eventProjectId` (Windows/web),
  `EventKinds` (Android).
- **Legacy keys and pages:** the top-level `slotCal` of before 2026-12-08 is read into the projects
  and no longer written; a project's `hidden` is dropped. Routine log pages Ingepland become events
  in their category's calendar and the pages go.
- **Not in this change:** the dead `time.opdracht` code (folded into the extra fields since
  2026-11-29; it still runs through the timer push format) is left for a separate clean-up;
  routine categories versus project settings waits on the UX analysis.
- **Privacy:** nothing new is stored or sent; `PRIVACY.md` is unchanged.
- **Other apps:** nothing here goes to the template.
## 2026-12-15: Back to 1.53.3, released as 3.1.0

Wim found that the updates since Routines (1.54.0 to 3.0.0) had made the app worse and asked to go
back to the version before Routines. The phone, watch, widgets, PC app and website are the code of
1.53.3 again, released under a higher number (3.1.0), because phones refuse to install a lower
version. The server stays as it was in 1.53.3 too, apart from the fix that keeps Notion's webhook
code from being read or replaced once it is set up. Nothing is deleted: the synced settings keep
the newer keys (routines, weekly goals, start place) because 1.53.3 keeps keys it doesn't know;
projects that 3.0.0 made from routine categories show as ordinary projects; routine moments in
Google Calendar show as ordinary events; the routine databases in Notion stay unused. All newer
work stays in git under the tags v1.54.0 to v3.0.0.

## 2026-12-15: The calendar with its drawer (Routines back, Tijd a page of its own)

After the step back to 1.53.3, Wim gave a free hand for a new structure and approved this one:
the calendar brings everything together, tasks and routines are its inbox, the rest is a step
away. Built on the tested code of 2.1.0 with the structure fixes of PR 334 (Routines, Health
Connect, weekly goals, the calendar with one list), then changed:
- **Drawer = Taken | Routines.** Tijd left the list and is a page of its own behind an icon in
  the top bar; it is for a quick look, Notion stays the place to invoice. A stored "time" list
  falls back to Taken.
- **Quick switch** at the top of each list (Wim's idea): Taken Deadline | Project, Routines
  Periode | Categorie, remembered per list; it left the filters. Per project the heading carries
  the project's weekly goal.
- **Projecttijd** replaces the word Tijdslot in every language ("Project time", "Projektzeit",
  "Temps de projet", "Tiempo de proyecto", "Tempo di progetto"). It is made only with "+"; dragging
  a project from a list is gone (Wim: too complicated). The synced format is unchanged.
- **"+" order** Afspraak, Projecttijd, Taak, Routine, Timer. **Settings** behind the account icon.
- **Routine categories in the calendar filter** (e.g. Medicatie out of the calendar), kept with
  the device's hidden calendars as `rc:<category>`; nothing synced, nothing new stored elsewhere.
- **Privacy:** nothing new is stored or sent; `PRIVACY.md` is unchanged.
- **Other apps:** nothing here goes to the template.

## 2026-12-15: Routines under projects

Wim: routine categories duplicated what a project already has (calendar, busy or free, colour).
A project now lists the routine categories it holds (`routineCats`, synced, written only once
set). Its routines are planned in the project's Projecttijd calendar, in its colour; a category in
no project keeps its own settings, so nothing has to be moved and older apps keep working. A
separate routines database per project was considered and left out for now: every routines
database needs its own log database, and one database with categories covers the need.

## 2026-12-15: Private mode for presenting

Wim asked for private projects and a toggle to hide them while presenting ("it should not impact
widgets, watch or notifications"). Projects and calendars get a synced `private` switch (written
only once set); the toggle itself is per device, because presenting happens on one screen. Private
items show with the title "Privé" instead of blurred text: a blur can still be read
at some sizes and costs a custom effect on every platform. They can't be opened, and the lists,
search and Tijd leave them out.

## 2026-12-15: One list of tasks and routines in the drawer

Wim: "you plan a task but tick off a routine > what? Both are for planning or ticking off?" The
drawer's Taken and Routines became toggles of one list instead of two lists: a routine goes in
the deadline group of its period, or under the project that holds its category. Toggles instead
of a filter sheet: switching the kinds is the most frequent choice in the drawer, so it stays one
tap. The opened pages (Taken board, Routines page with its stats) stay separate.

## 2026-12-15: Colour per task source, not per item

Wim asked for a colour per item under a project. The colour is set per task source (a Notion
database, ClickUp list or Google Tasks list) and defaults to the project's colour; single tasks and
calendar events don't get their own colour, so a project still reads as one colour family and
events keep their calendar's colour. Stored as an optional `color` on the source, only written once
set, so older apps keep the source as it is.

## 2026-12-17 Routine form in a logical order; a calendar per new Projecttijd

Wim found the routine form's order illogical (the length came before how often, the icon and reminders
were split by supply and Health Connect, and on the PC the project sat above the name).

- **Routine form, every app:** name; project (a new routine, when there are several) and category
  in one card; Herhalen; Tijden (times, Altijd inplannen and Standaardduur together; a "X keer per"
  routine has no times, so the card is Planning with only the length); Herinnering; Voorraad;
  Automatisch afvinken (Health Connect); Icoon last, as its picker is large and optional. This
  replaces the separate Planning section of 2026-12-16.
- **New Projecttijd, every app:** the form has Agenda next to Tonen als. It starts on the project's
  slot calendar and again when another project is picked; another writable calendar can be chosen for
  this slot. A project without a slot calendar yet keeps the one of its first slot.
- **Recognising slots:** an event with Planner's slot description and the id of an existing project
  (`plannerProject`) is a slot in any calendar, so a slot saved in (or moved to) another calendar stays
  a slot. The old rule (a project's slot calendar plus the description or a project's name as title)
  still applies.

No new synced keys, no data migration, no new dependency, no network change.

## 2026-12-16: The main Google account's photo on the account button

Wim: "Can we fetch the user's Google avatar (main account only)?" The account button at the end of
the top bar (phone, PC, website) shows the main Google account's profile photo instead of a
generic icon; without a photo (Google's own placeholder counts as none) or when it can't load, the
first letter of the name or e-mail address; signed out, the account icon. The name and photo
address come from the People API (`people/me?personFields=names,photos`, people.googleapis.com,
already used for guest suggestions) with the `profile` scope the main sign-in already has, so no
new permission. Extra Google accounts are never read for it.

The photo itself is served by Google's image server, `*.googleusercontent.com` (usually
`lh3.googleusercontent.com`): a new network host, allowed for this photo only. The Windows app and
website load it as an image (CSP `img-src https://*.googleusercontent.com`, no referrer); the
Android app fetches it without any sign-in (`data/api/PhotoClient.kt`, https on that host only,
512 KB at most). Only the address Google gave is ever loaded. The name and photo address (and on
Android the photo) are kept on the device only (`planner.me`, `planner_profile.json` and
`planner_profile_photo` in the no-backup folder), so the button shows them at the next start and
offline, and are forgotten when signing out of the main account. No new dependency.

## 2026-12-16: Drawer filter apart from the calendar filter (Android first)

Wim's feedback on PR 343: projects, task sources and routine categories belong to the drawer's list,
not to the calendar. The calendar filter keeps calendars only and saves its default in `cal.on`; the
drawer gets its own filter and default (`listDefaults.drawer`). The drawer filter no longer hides
planned items in the grid. Task-source order uses up/down arrows on the cards (no own order page) and
the per-source colour row is gone from the phone (the synced `color` stays). Older `listDefaults.calendar`
values are ignored.

Sorting (Wim: "arrows up and down are fine, ideally no separate page", consistent across objects):
every ordered list on the phone uses `MoveArrows` on its rows; the Volgorde pages for projects and
routines and the drag handles in Settings and in a slot's or meeting's tasks are gone. Routine order
moved under Project › Routines.

## 2026-12-16: Four places in a bottom bar, defaults for lists (Android first)

Wim, after exploring Upcoming / Plan / Review tabs: the version with separate places was better.
The phone gets a Material bottom navigation (a rail on a tablet) with Calendar, Tasks, Routines and
Time. The calendar's drawer only serves dragging: project chips on top (dropping one makes project
time of the usual event length, 60 minutes) and tasks and routines in one list, without switches or
filters. Tasks, Routines and Time share one top row: a period dropdown chip, a grouping dropdown
chip and the filter. A list's current choice stays on the device until Clear; "Save as default"
keeps it in the synced settings as the new top-level key `listDefaults` (only written once saved,
so older apps keep it as an unknown key), and the calendar filter's Save as default switches the
hidden calendars off in `cal`. The avatar opens Projects with Calendars, Accounts and Settings;
Settings keeps Appearance (with week start), Notifications and Backup. The time entries always show
Open and Delete. Built on Android only so Wim can try it in Planner Dev; PC and web follow once
he approves the phone. PC and web (2026-12-16): the same top row, filter panel (Group by, Period,
Save as default, Clear) and `listDefaults` keys and encodings (`windows/src/lib/listDefaults.js`), the
folding summary as the first row, and one tick circle (`TickCircle.jsx`) for tasks and routines.

Wim's first round of feedback (same day): every calendar of every account now loads, and the
calendar's filter is the one place to show or hide them: it lists all calendars, the projects, the
task sources and the routine categories, keeps its choice on the device until Clear, and Save as
default writes `cal.<id>.on` (which the rest of the app follows) plus `listDefaults.calendar` for the
other keys. Settings › Calendars lost its switches: it is the cross-account order (with the Compact
order) and a tap opens a calendar's page. Private mode is removed. The stat cards scroll with the
page; a project's weekly goal shows on its row in Time's card, not on its heading. Every tab has the
same plain "+". A project's Routines page holds the routines' Notion databases (still one pair for
all projects, split by category) and the order; Accounts no longer lists Routines.

Round 2 (Wim, same day): routines get their own Notion databases per project, several per project
like task sources ("Separate. And just like task databases, option to add multiple per project").
Stored as `projects[].routineSources` (additive; `routines` keeps the first pair so the PC, the
website and the server keep reading it until they follow). Planner's template stays the default
for routines and linking is second; task sources keep linking as the default and gain an optional
"New Notion database" from Planner's template. That database is made with Notion-Version
2026-03-11 (as the views calls), because the version the rest uses can't make a Status column.

## 2026-12-16: Keep the phone's tabs built instead of rebuilding them

Measured on Wim's Pixel 9a (debug build): every switch back to Kalender cost one frame of about
1.25 s, because the calendar (week grid, drawer) was built from scratch each time, and a week swipe
recomputed every day's blocks on each step. The phone now keeps the calendar and the last list tab
composed and only lays out the chosen one (`KeepTabs` in `MainScreen.kt`); the week grid keeps each
day's blocks per data version and keys its columns by day, so after a swipe only the new days are
built. Costs a little memory; no new dependency. A baseline profile (androidx.profileinstaller) would
help the release build further but is a new dependency, so not added without asking.

## 2026-12-16: PC, website, watch and widgets follow the phone's layout

Wim: the phone's layout is right; the other devices follow it. Same behaviour, words and order;
only the look fits a big screen and a mouse.

- **Four places** in a rail on the left (a bar at the bottom on a phone-width window): Kalender,
  Taken, Routines and Tijd. The top bar has no "+" and no chart icon any more; a round "+" with the
  running timer beside it sits at the bottom right of every place. The avatar opens Instellingen.
- **Side panel next to the calendar** = the phone's drawer: project chips on top (drag one onto the
  grid for an hour of project time, click one for a new project time), then tasks and routines in
  one list, with its own filter (projects, task sources, routine categories, Clear, Save as default
  in `listDefaults.drawer`). It filters only the list, not the grid.
- **Calendar filter**: calendars only; Save as default switches hidden calendars off in `cal.on`.
- **Taken, Routines and Tijd**: a period chip and a grouping chip, the filter at the end, Save as
  default (`listDefaults`, the phone's keys and encodings); the summary is the list's first row
  and folds.
- **One tick circle** for tasks and routines everywhere (PC, website, widgets, watch).
- **Instellingen**: projects first (arrows to order, Project toevoegen), then Agenda's, Accounts
  (with Windows start-up and Back-up), AI-assistenten, Meldingen and Weergave. No order pages:
  every sortable list has up/down arrows on its rows. A project's parts are pages of the project.
- **Routine databases per project** (`projects[].routineSources`, written by the phone) are read on
  PC and web and by the server's assistant tools (MCP).
- **Private mode** is removed everywhere. Time entries always show Open in Notion and delete (the
  two switches are gone).
- **Watch**: pages Kalender, Taken, Routines and Tijd, with tick circles.
- **Widgets**: the title opens the matching place, tasks and routines have tick circles (a routine
  ticks at once, in its project's colour), the calendar widgets show the time logged.

No new synced keys beyond the ones the phone already writes (`listDefaults`, `routineSources`), no
new dependency, no network change.
## 2026-12-16: Phone loads off the drawing thread, less often, and routine logs by what changed

Wim: the phone stutters (calendar, drawer, zoom) because of how data loads. Found in the code, not
measured: every 60 s everything was read again (all calendars, task sources, time), the answers
were read, merged and saved as JSON on the thread that draws the screen, and each load (even one that
found nothing new) made the calendar work out every day's blocks again and rebuilt reminders,
widgets and the watch snapshot on that thread. Routines went through the whole log (thousands of
rows) per routine, row and day. Now on Android: long answers, task and event pages, the offline
copy, the reminders and widgets are worked out off the drawing thread (`Dispatchers.Default`); a
load keeps the lists that came back the same (`PlannerData.reusing`), so nothing downstream redraws;
the poll while open is every 5 minutes (push brings changes made elsewhere at once); the routine log
is indexed per routine and per day (`RoutineLogList`) and after the first load only log pages
changed since the last load are read (`Routines.logChangedFilter`), with a whole read on
Vernieuwen and every 6 hours. The log is read from the week before last month (what the calendar,
drawer, stat cards and Routines tab show); the full 120 days only once a routine's stats open or the
calendar goes further back, or Health Connect fills in ticks. A Google events list on one page is
asked again with its etag (`If-None-Match`): Google answers 304 when nothing changed and the events
read last time are used (`EventLists`, memory only); any change gives a new etag, so nothing can be
out of date. Notion and ClickUp tasks keep a whole read (filters and deletions make partial reads
risky), now every 5 minutes. No new dependency. PC and website unchanged.

## 2026-12-16: A project's Routines page looks like its task sources

Wim: on the phone a project's routine databases looked different from its task databases, a
category's colour could not be changed anywhere, a routine in the order could not be opened, and the
routine's length is really the default length when it is planned. Now, on phone, PC and website:

- **Project › Routines** is built like Takenbronnen: the heading carries one "Toevoegen" menu
  (Databases aanmaken in Notion, Bestaande database koppelen), each pair of databases is the same
  card as a task source (arrows, delete, the categories it takes).
- **A card per category** of the project: arrows for the order, **Kleur** and **Standaardduur**.
  A category's own colour (`routines.cats.<name>.color`, an existing synced key) now wins over the
  project's; without one the routine keeps the project's colour. The category cards on the hidden
  Instellingen › Routines page (calendar, busy or free, length) are gone: since every project has a
  Projecttijd calendar those calendars were no longer used; stored values stay and still apply where
  a project has no calendar.
- **A tap on a routine** in the project's order opens the routine.
- **In the routine's form** the length sits in its own **Planning** section and is called
  Standaardduur (minuten).

No new synced keys, no data migration, no new dependency, no network change.

## 2026-12-16 The summary's period is its own; the list shows everything

Wim: with Taken or Tijd grouped by date, the period buttons were of little use, and on the desktop
he wants every group in the list with the summary counting only this week. Decided (Wim, "Oké",
then "Per project – Deze week / Deze maand – Geavanceerd filter; Per datum – Geavanceerd filter"):

- The summary on Taken, Routines and Tijd has its own period, a menu on the summary itself (the
  shared periods without Aangepast; this week by default), device-only and not part of the list's
  default. It also sets the period Tijd's weekly goals measure.
- The lists show everything by default. Taken's and Tijd's own period sits in the filter and, only
  while grouped per project, as a chip on the row. Routines' list has no period any more.
- An open task with a deadline before today passes every date filter (Te laat is never hidden).
- A device from before keeps its period for the summary; its lists go back to Alle. Tijd loads the
  entries both periods need.

Device keys only (phone `time_stats_period`, `tasks_stats_period`; PC `timeStatsPeriod`,
`tasksStatsPeriod`). The synced list defaults keep their keys: Tijd's `period` now defaults to
`all`, Routines' `period` is no longer written or read. No new dependency, no network change.


## 2026-12-16: Clearing a field happens in its picker; more actions get Ongedaan maken

Wim chose that a filled value is cleared only in its own picker (Wissen in the date and time
pickers, Geen in a list, Geen taak in the task picker), on every platform, so it can't happen by
accident; list rows keep their ✕ (`docs/ui-rules.md`, Fields). The audit of spec 4.4 also added
Ongedaan maken where it was missing: a task linked to or taken out of a meeting, a task added to a
slot from its panel (PC/web), a new task, a new slot, a routine saved or made, and a removed moment
of an "Altijd inplannen" series (PC/web). A new time entry still has only its toast.

## 2026-12-16 Snooze 30 minutes for tasks and routines; notifications survive a restart

Wim: "Can you make snoozing for tasks & routines in the notification 30 minutes instead of 15? For
events keep 15. Make sure notifications are restored after app closure, crash or reboot."

- Snooze on a task's or routine's reminder (also a combined one) shows it again after 30 minutes
  ("Snooze 30 min"); events and birthdays keep 15 minutes ("Snooze 15 min"). Android only: Windows
  and the website have no notification buttons.
- Snoozes are kept in the phone's device-only `planner_alarms` file and set again with every
  reschedule, so a restart or a stopped Planner no longer loses them; one whose time passed while
  the phone was off comes at once.
- The reminder notifications that show are kept there too and forgotten when swiped away (delete
  intent), tapped or answered. When Planner's process starts, the ones Android took away come back
  quietly (a task's or routine's for a day unless it was done, an event's until it starts).
- A routine's reminder whose time passed while the phone was off comes once, while its moment is
  still open, as tasks and events already did.

Rejected: telling a reboot from a swipe by comparing with what shows (a stopped Planner also clears
its notifications, so the app can't tell them apart without the delete intent). No new synced keys,
no new permission (`RECEIVE_BOOT_COMPLETED` was there), no new dependency, no network change.

## 2026-12-16: A routine's Planning card has no Bezet/Vrij and no bin per moment

Wim: busy or free is already set in Settings (the project or routine category), so the routine's
form no longer asks it per moment (phone, PC, web). A new moment takes the setting; a moment that
already has a Google event keeps its own. Fields are cleared in their picker, never with a cross or
bin beside them (Wim's choice in the audit, 2026-12-16), so the bin per moment is gone: Wissen in a
moment's picker (PC/web: clearing its day) takes it away, with several rows its row goes, the only
row becomes Niet ingepland (`clearPlanRow` / Android `Routines.clearPlanRow`). Opslaan then shows
the toast with Ongedaan maken.

## 2026-12-16: Colour per task source back, no category filter per routine database

Wim, after 3.5.0: now that a routine category can have its own colour over its project's, a task
source (several per project) should be able to as well; time tracking needs none. The synced
`color` on a source was kept when its row was hidden on 2026-12-16, so the "Kleur" row returns on
every task source card (phone, PC, website), built like a routine category's (Project color by
default). The Categories choice on a project's routine databases goes from every app ("not
needed"); a stored `cats` stays and keeps applying, so nothing moves between projects. On the
phone the summary's fold no longer jumps at its end: the gaps fold with the list and the size uses
a spring without bounce (the expressive spatial spring overshot).

## 2026-12-16: Notification switches live on the page of their source

Wim agreed to move what is about one source to that source's page: the Meldingen switch is on a
calendar's page (the phone now has it too), a project's page, each task source's card and each
routine category's card. The general Meldingen page keeps the settings that hold for everything
and lists, under "Uit voor", what is switched off, each row opening its page. New: a task source
can be switched off on its own (`notify: false` on the source, only written when off, so older
apps simply keep notifying). The calendar, project and category keys are unchanged. A lead time
per source was left out: events follow Google's own reminders and routines their own times, so only
tasks could use one, and one lead for all tasks stays simpler.

## 2026-12-17: Voltooien in a reminder opens the task

Voltooien on a task reminder used to turn the notification into the question "Taak voltooien?"
(Annuleren / Voltooien). Wim found that untidy on Android. It now opens the task in Planner with
the same "Taak voltooien?" dialog its own Voltooien button shows, status choice included, so a
database that asks which done status no longer needs a separate "open the task" message. Alles
voltooien on a combined reminder opens "N taken voltooien?" with their names and one Ongedaan
maken. Morgen still works from the notification itself. Only Android has notification buttons, so
nothing changes on Windows, the website or the watch app's own reminders.
## 2026-12-17: Agenda's and Projecten as two big tiles on top of Instellingen

Wim: Agenda's and Projecten are neat pages that look alike, so they sit on top of Instellingen as
two big tiles side by side (after another app's settings), with the other pages below. Each tile
shows its icon, its name and its state ("3 van 5 zichtbaar", "4 projecten"). The projects moved
from the start page to the Projecten page, which keeps the arrows and Project toevoegen. Phone:
Material 3 tiles in the same tile group style (icon in a circle). PC and website: Fluent 2 cards
(icon above the name), Agenda's only after Google sign-in, as before; with one tile it takes the
whole width.


## 2026-12-17: The summary card has its own filter; no quick filters on the lists

Wim found the summary card on Taken, Routines and Tijd confusing: it followed the list's filter, its
parts filtered the list when tapped and its period was a drop-down. Now the list's filter filters
only the list, and the card only shows. A tweak button on the card opens "Overzicht filteren" with
the same choices as the list's filter, but for the summary: its period (shown as text on the card),
Taken's Deadline or Planning, the projects or categories and the property filters. It is kept on
the device only, next to the period that was already device-only; the synced list defaults don't
include it, so no settings format changed. The quick filters above the lists (grouping and period
chips) are gone on every platform: the filter button moved to the phone's top bar, like the
calendar's, and on PC and web it is the only thing on the place's toolbar row. "Opslaan als
standaard" moved into the filter's button row as a quiet text button, Material's pattern for a
third, lesser action (Fluent: a subtle button), instead of a separate full button. The calendar
filter is titled "Agenda filteren" like the other filters, and with one account its "Agenda's"
heading is gone. A new device groups Tijd per day, with every list on Alle.

## 2026-12-17: "X keer per periode" routines spread over the period in the calendar's list

A routine such as "2× per week" stood under Deze week until the week's end, so it looked as if both
times were due on Sunday. The list beside the calendar (and the Routines plan sections) now puts it
under Vandaag from the day its next time is due, with the times spread evenly from the start of the
period (⌊k × days / n⌋). Spreading from the start keeps the period's last days as slack for catching
up; the "behind" reminder on the period's last day stays as it was.
## 2026-12-17: Desktop feedback round (views as buttons, right-click menus, no project-time conversion)

Wim's Windows feedback, applied on every platform where it fits. Deleting project time whose series
is already gone in Google Calendar no longer fails: the occurrence just leaves the view (PC/web
`deleteSeries` in `lib/recurring.js`, Android `deleteEvent`). PC/web: the view dropdown became
buttons side by side (the phone already had them), project cards are equally high, no dashed frames
on every day while dragging (only the cell under the pointer lights up), the tick circle sits level
with a card's first line, routine icons are bigger in their circle, and the Taken tab no longer
drags (it has no calendar). Period lists run from long ago to far ahead on every platform. Back-up is
its own Settings page right after Weergave on every platform (the phone had it under Accounts).
"Omzetten naar projecttijd" and "Kopiëren als projecttijd" are removed everywhere (with the
cross-account event copy they used, `EventCopy`); "Opsplitsen in taken" and "Lengte aanpassen aan de
taken" stay. The PC and the website get right-click menus with everyday actions on events, tasks and
routines (`lib/contextMenus.js`); Android keeps its long-press for dragging.

## 2026-12-17: a clicked day always opens Dag

Wim: a day clicked in Week, 3 dagen or Maand, or a date in Planning, always opens in Dag on every
platform (before, in Dag or Planning, whichever was used last). The device-only setting that kept the
last one (`dayView`, Android `day_view`) is gone; `lib/dayOpen.js` and `DayOpen` always answer Dag.

## 2026-12-17: the side panel beside the calendar no longer folds

Wim: folding the Taken panel beside the calendar on the desktop and website isn't needed. The fold
button and the narrow strip are gone, and so is the device-only `sideClosed`. The sheet under the
calendar on a narrow window still folds to its head.

## 2026-12-17: planned routines look like planned tasks in every view; one tick ring size

Wim: planned routines must look the same as planned tasks. In Maand on the phone a task's chip is
filled with its colour, while a routine's chip was a white surface with a coloured border; a
routine's chip there is now filled too (black or white text by the colour, a red dot for a missed
moment as for an overdue task). Dag, Week and the all-day row keep the task block's look (plain
surface, coloured border) for both; Planning and the PC/website already drew both alike. On the
PC and website the tick ring of a task (20 px) and a routine (28 px) didn't line up: every ring is
now 26 px, as the phone's.

## 2026-12-17: The watch waits a minute for the phone's answer

Wim got "Telefoon niet bereikbaar" when he ticked a task off on the watch. The watch gave the
phone 20 seconds to answer, but one request from the phone to Notion, ClickUp or Google may take
20 s to connect and 30 s to read (`data/api/Http.kt`), so a slow network on the phone looked like
a missing phone. The watch now waits 60 s, shows "Telefoon antwoordt niet" when no answer comes
(and keeps "Telefoon niet bereikbaar" for no phone with Planner at all), and the phone always
answers, "Lukte niet" when something on the phone throws, instead of leaving the watch waiting.

## 2026-12-17: A watch tap also goes to the connected phone when Planner's capability is missing

"Telefoon niet bereikbaar" came at once on Wim's watch: the watch found no phone that declares
Planner's capability (`planner_phone`), although nothing about it changed in 3.7.0. Wear OS can
lose an app's capability for a while (for example after an app update). The watch now sends the tap
to the connected phone itself when no phone declares the capability (`WatchStore.phoneNode`);
Planner there answers as usual, a phone without Planner doesn't ("Telefoon antwoordt niet").

## 2026-12-18: one-tap Google sign-in on Android (play-services-auth) and a setup screen

Wim asked for an easier sign-in for an existing account and a loading screen on the first load
("Akkoord" on the mockups in the onboarding thread). The Android app adds
`com.google.android.gms:play-services-auth` (Google's own, the library for Google Play services'
AuthorizationClient): the Google button shows the phone's Google accounts and hands a one-time code
for the existing web client; the worker swaps it at `POST /auth/google/native` (no redirect
address), so the tokens are kept exactly as after the browser sign-in. No new host, no new
permission, no data kept. Without Google Play services or an Android OAuth client in Google Cloud
(`docs/sign-in-setup.md`, step 6) the browser sign-in takes over. The first load on a device shows
the setup screen (spec section 6, item 9) instead of an empty calendar; the notification and exact
alarm permissions moved from a system prompt on the first main screen to one screen asked once.

## 2026-12-18: Which notifications come is set per device

Wim doesn't want his medication reminders on the PC. Every on/off for notifications (the kinds, each
calendar, project, task source and routine category, the long-running timer) is now kept on the
device: `device.notify` on Windows and the website, `notify` in the phone's `planner_device`; the
watch follows its phone. When notifications come (Vooraf, Hele dag, the birthday times, the timer's
hours) stays synced. The synced switches are not removed from the settings document (older apps
read them; the format stays the same) and a device without its own choice starts from them, so
nothing changes until something is switched. The per-source switches left the source pages (PR 358)
for Meldingen's own pages, one per part (Afspraken en projecttijd, Taken, Routines, Lang lopende
timer), each with its main switch, Herinneringen (synced), kinds and list, and a device mark beside
every per-device switch (Wim's design, 2026-12-18). A project's switch no longer covers the
long-running timer, and birthdays only follow the Verjaardagen switch.

## 2026-12-18: Exact alarms through USE_EXACT_ALARM (phone and watch)

Wim turned off Google Calendar's own notifications, so Planner's reminders must come on time. The
watch has no screen to allow `SCHEDULE_EXACT_ALARM` (denied by default on Wear OS 5+), so its own
reminders fell back to inexact alarms that can come up to an hour late in Doze (notification audit
N9, `docs/audit/2026-12-18-notifications/`). Wim chose (decision card) to declare `USE_EXACT_ALARM`,
which Android grants at install to apps whose core function is a calendar or reminders, on the phone
and the watch; `SCHEDULE_EXACT_ALARM` stays for Android 12 only (`maxSdkVersion="32"`). The code
still checks `canScheduleExactAlarms()` and falls back to inexact alarms.

## 2026-12-18: A date above the hours makes a whole-day item

Without whole-day items there is no all-day row (2026-12-16), so in Dag a tap on the date did
nothing (it opens Dag, where you already are). Wim chose option A from mockups
(`allday-create/` in the project files) over an always-visible empty strip: in Dag the date makes a
whole-day item; in 3 dagen and Week a tap still opens Dag and holding the date makes one, as holding
a day in the month. The PC and website add a "+" beside the date on hover or focus. Rule:
`HeaderLines.dateTap` (Android) and `lib/dateTap.js` (Windows/web).

## 2026-12-18: planned tasks and routines are outlined in every phone view

Wim noticed that on the phone the month filled planned tasks and routines with their colour, while
Dag, 3 dagen and Week drew them outlined (and Planning gave them a light fill). He chose (decision
card) "outlined everywhere": in Maand and Planning too, a planned task or routine moment is now a
plain surface with a 1.5dp border in its colour (`plannedLook` in `ui/calendar/PlannedLook.kt`),
so it never looks like an event, which stays filled. This replaces the 2026-12-17 choice to fill
routine chips in the month. The PC and website already drew them alike in every view (light fill,
dashed border) and are unchanged.

## 2026-12-18: the watch's reminders get the phone's buttons

Wim: on the watch the reminders only had "app openen", not the buttons of the phone. Since
2026-12-07 the watch shows the phone's reminders as its own notifications (and since 2026-12-12
from its own alarms), and those were left without buttons on purpose (2026-12-09, "keep the watch
simple"). That choice is reversed: the watch's copy now carries the phone's buttons that work on a
watch (`WatchNotice.BUTTONS`: Snooze, Timer starten, Voltooien, Morgen, Stoppen, Gedaan, +1,
Overslaan). Deelnemen, Route and Inplannen open a link or the phone's planner and stay on the phone.
The phone sends the buttons with the notice and its own stored reminder; a button opens the watch
app, which asks where it always asks and sends `WatchAction.QUICK` to the phone, which runs the
same change as its own button (`QuickActionReceiver.fromWatch`) and takes its own copy away. Opening
the watch app gives the confirmation and a place for the question; a background receiver could not
wait the minute a slow phone may need. No Ongedaan maken on the watch.

## 2026-12-18: phone and watch clear each other's reminders themselves

Wim: swiping a reminder away on the phone or the watch left it on the other. Since the watch shows
the phone's reminders as its own notifications (2026-12-07) the phone's copy is local only, and
Android's dismissal id (`WearableExtender.setDismissalId`) only syncs notifications Android itself
copies to the watch, so it never covered these. Now each app tells the other: a swipe, a tap or a
button sends `WatchDismiss` (its id and the reminders it stands for) on `/planner/dismiss`, and the
other side cancels the matching notification (`ReminderRules.dismissedBy`; a combined one only when
all its reminders went). The watch also keeps its own alarm for those reminders quiet.

## 2026-12-19: Voltooien from the watch is confirmed on the watch

Wim: Voltooien on a watch notification made him confirm on the phone. Two causes. When Wear OS
had lost the watch app's `planner_watch_notices` capability for a while (as with the phone's
capability, PR 372), the phone left its own notification to Android's copy on the watch, whose
Voltooien opens "Taak voltooien?" on the phone. The phone now falls back to the connected watches
whose `/planner/scheduled` item lists reminders (a watch only writes ids while it may show
notifications; `ReminderRules.noticeNodes`). And a Notion database without "Status bij voltooien"
and with several done statuses answered "Rond af op je telefoon": the phone now answers `CHOOSE`
with the statuses (`WatchResult.choices`, `WatchComplete.step`), the watch shows "Kies een status"
and sends the action again with `WatchAction.status`; the phone keeps it as the database's choice.

## 2026-12-19: Text in the phone's week and month grids grows to 1.15x at most

The AI testers on phones with text at 1.3x and 1.5x found the week and month views unreadable:
day numbers, sums and titles were cut to a few letters in columns of a few millimetres. In a grid
with several days side by side (`TimeGrid` with more than one day, `MonthView`) the text now grows
with the phone's setting up to 1.15x (`calendar/DenseText.kt`), as Google Calendar does. The day
view, lists, forms, settings and the PC keep the full text size.

## 2026-12-19: MCP sign-in for any assistant, with a consent page

Wim wanted Meta's Muse, ChatGPT and other assistants to connect to Planner's MCP server, not only
Claude. Registration now accepts any https redirect address (plus loopback for local clients).
Because any website can then register, `/mcp/authorize` shows Planner's own consent page first
(which app, which host the sign-in returns to, Allow/Deny), bound to the browser by a cookie, before
Google's sign-in. Nothing new is stored. Cloudflare's Browser Integrity Check blocked non-browser
clients on `/mcp` (error 1010); a zone WAF rule skips it for `planner.wim.to` paths `/mcp*` and
`/.well-known/oauth*`.

## 2026-12-19: A task keeps its own time inside its time slot

Wim: "I want to be able to add a task to a timeslot (eg 10-17 h) and yet have the task have a
planning time that is different but within that window (eg 15h)." Until now every task in a slot
was planned at the slot's times, and a task at another time on the slot's day was planned back
(2026-12-11, 2026-12-15). Now, on the phone, PC and website alike (widgets and watch show it too):
- A task is in its slot while its own planning lies inside the slot's window. Its row shows that
  time ("15:00") when it differs from the slot's.
- Dropped on (or added to) a slot, a task whose time already lies inside keeps it; any other gets
  the slot's times, as before. Planned again in Planner at a time inside the window, it stays in
  the slot; anywhere else it leaves the slot.
- A time outside the window, set elsewhere (Notion, ClickUp, Google): the task shows at that time
  and is no longer in the slot. Planner no longer plans it back ("taken mee verplaatst" on load is
  gone for slots; it stays for meetings). Chosen over replanning because the task's own planning is
  what the person set last, as for a task moved to another day.
- A slot moved or resized in Planner takes its tasks along by as much as its start moved, kept
  inside the new window. A slot moved in Google Calendar itself no longer pulls its tasks along on
  the same day (before, they followed); its tasks show at their own times.
- No format change: the slot description and the planning document stay as they are.

## 2026-12-20: Tasks keep their own time in any event, not only in time slots

A task planned inside a recurring event (an ordinary event, not a slot) was dropped on that
event and it got the event's start and end: 2026-12-19 had built "keeps its own time" for time
slots only. Every timed event that holds tasks now follows the same rule on the phone, PC and
website (widgets and watch show the time too): a task inside keeps its time when it joins, stays
linked when replanned inside, moves along when the event is moved in Planner, and is only planned at
the event's times after loading when it lies outside the event.


## 2026-12-20: Any task joins any slot; pickers show the own project first

Wim: a task can be added to any event, but slots only took tasks of their own project. Dragging a
task onto a slot now links it whatever its project (phone grid and Agenda, PC/web grid). To keep the
pickers short, a slot's or event's task picker and the task form's Tijdslot menu list only the
project's own tasks and slots; other projects' tasks and slots that haven't ended are found by
typing in the search. Still per project, on purpose: the timer/time entry task picker (a time entry
belongs to its project's time database) and merging two loose tasks into a new slot (a new slot
needs one project).

## 2026-12-20: a missed planned routine is not overdue in the calendar

Wim: "Planned routines should not be treated as overdue tasks and get highlighted in the calendar
when their goal is not met". A
planned routine moment that passed undone (missed) is no longer drawn in the overdue colour in any
calendar view on the phone, PC or website (Dag, 3 dagen, Week, Maand, Planning, the all-day row):
it fades as a past item, like a done or skipped moment, without a symbol; a screen reader still says
"Gemist". The Routines tab, its 4-week grid, the stats strip and the Routines widget keep showing
missed in red: there it is a record of how the routine went, not a calendar item. One rule in both
apps (in the calendar the fading ended on 2026-12-29, see there).

## 2026-12-20: Notification audit after a snoozed reminder vanished

Wim: a snoozed routine reminder came back and disappeared at once, on the phone and the watch.
Cause: every showing of a reminder used the same Wear OS dismissal id (`planner.reminder.<id>`).
Wear OS keeps dismissed ids for days and removes a new notification that reuses one, on the phone
and the watch ([Bridging options](https://developer.android.com/training/wearables/notifications/bridger)).
Snooze took the first notification away, so its return was removed by the system. Fixes:
- The dismissal id now holds the moment of that showing (`WatchCodec.dismissalId(id, at)`, and
  `WatchNotice.at` so phone and watch name the same one). A snooze's return, a reminder shown again
  after a failed button or a restart, and a moved appointment's new reminder each get a new id.
- The watch app no longer runs the intent it was first opened with again when Wear OS recreates
  it or it is reopened from Recents (as the phone app already did). Before, a reminder button
  such as Snooze, or a tap's dismissal, could be sent a second time.
- A routine moment with "Blijven herinneren" no longer repeats while it is snoozed (phone and the
  watch's own alarms). Before, a repeat could come a few minutes after Snooze.
- The watch gets snoozed reminders in its list of coming reminders, so a snooze also comes back on
  the watch while the phone is out of reach.
Rejected: keeping one id per reminder (Wear OS gives no way to take an id off its list of
dismissed ones).

## 2026-12-20: The list widgets are drawn again at unlock

Wim: the Planning widget sometimes disappears. Since Android 16 QPR1 the home screen on Pixel
phones (Wim's is a Pixel 9a) sometimes drops a widget's scrolling list while the phone is locked
and shows it empty until the app draws it again; other apps' list widgets, Google Tasks' own
included, were hit the same way ([tasks/tasks#3847](https://github.com/tasks/tasks/issues/3847)).
Planning and Agenda en taken are the two Planner widgets with such a list. While the app runs,
`PlannerApp` now listens for unlock (`ACTION_USER_PRESENT`; Android sends it only to a receiver
registered at run time) and draws those two widgets again with `Widgets.drawLists`, from what is
already loaded (no network, no sync), at most once every two minutes (`WidgetWake`). Wim asked
about battery: that is two widget drawings of a few dozen milliseconds per unlock at most. No new
permission or dependency. Rejected: also at every screen on (the screen turns on far more often
than the phone is unlocked, for notifications too), drawing every widget (the others have no list)
and a receiver in the manifest (Android doesn't deliver this to one).

## 2026-12-21: New events can repeat

Wim: "Also can't create recurring events?" Planner could change and delete a repeating event, but only
a calendar file or a routine could make one. The new-event form now has Herhalen on the phone, the PC
and the website (spec, "Recurring events"): every day, week (on chosen days), month or year, with an
optional last day. It writes one RRULE; no new dependency or permission. The start's own weekday can't
be switched off, because Google shows the first event on its date even when the rule leaves that day
out. Left out: changing the rule of an existing event (its linked tasks and meeting note hang on
the event's id, which becomes the series' id), intervals such as every two weeks, and ending after a
number of times.

## 2026-12-22: Repeat options as in Google Calendar

Wim: "feature parity with Google Calendar is the goal." On the phone, the PC and the website an event
can now also repeat every so many days, weeks, months or years, monthly on a weekday (the fourth or
last Tuesday) and end after a number of times, and an existing event's repeat can be changed or
removed (spec, "Recurring events"). This replaces what the 2026-12-21 entry left out. The rule is read
from the series in Google when the event opens (one extra request); rules made elsewhere that the
form can't show stay untouched. A changed rule asks for this and following or all events only. Google
gives the occurrences of a changed series new ids, so tasks linked to the opened event are moved to
the new one; a task linked to another occurrence of that series can lose its link. No new
dependency, permission or address.

## 2026-12-22: Google Meet, visibility, attachments, guest permissions and time zones

Wim, after the list of what Google Calendar has and Planner lacked: build these five "if possible
through the API". All five are, on the phone, the PC and the website (spec, "Google Calendar's other
event options"). Attachments only by a pasted Google Drive link: Google's calendar takes only Drive
files, and choosing or uploading one in Planner needs access to someone's Drive, which Planner doesn't
ask for. For the same reason Planner can't read a file's name or share it with the guests. One time
zone per event, not one for the start and another for the end. Every write to an event now says that
Planner knows calls and attachments (`conferenceDataVersion=1`, `supportsAttachments=true`); without
it Google ignores them. No new dependency, permission, sign-in scope or address.

## 2026-12-22: Attachments chosen in Google's own file picker

Wim: include it. Next to pasting a link, an event's attachments can be chosen from Google Drive, on the
phone, the PC and the website (this replaces "only by a pasted link" above). All three use Google's
picker for apps: a consent page (`trigger_onepick`, scope `drive.file` only) that comes back through
the redirect address Planner already has. Not the JavaScript picker for websites: that needs Google's
scripts and an API key in the page, so a looser Content Security Policy, and doesn't work in the PC
app or on the phone. `drive.file` gives access only to the picked files, so Planner still can't look
around in someone's Drive. Only the server gets the token: it reads the files' names, links and kinds
(`www.googleapis.com/drive`), then drops the token; nothing is stored. The token isn't revoked,
because Google would end the whole sign-in with it. The website opens the picker in a small window, so
a half-filled event isn't lost. Google asks for consent at every choice; that comes with this picker.
No new dependency or Android permission.

## 2026-12-23: What the full audit by Fable changed

One round (`docs/audit/2026-12-23-full/report.md`). The choices in it:

- **Notion's workspace is asked from Notion, not taken from the app.** The list of accounts per Notion
  workspace (for change messages) took the workspace an app sent. Anyone with a Google account could
  put themselves on another workspace's list and push its real members off it (20 places). The server
  now asks Notion (`GET /v1/users/me`) with the sign-in's own token. No new address (`api.notion.com`)
  and nothing new stored: the sign-in carries a mark that it was checked.
- **A ClickUp or Toggl sign-in is no longer deleted on an app's word.** `POST /tokens/<service>/refresh`
  deleted it at once; the server now asks the service itself, twice, minutes apart, as for Notion and Google.
- **The phone's sign-in file is only started over when it can never be read again.** Any error opening it
  deleted it, which signed the phone out and threw away what waited to be sent. After a passing keystore
  error the phone now leaves everything as it is for that start. A sign-in or sign-out made during such a
  start is remembered (a small file outside the backup) so the old file can't bring back who was signed in before.
- **The PC's "network door" takes Toggl's API token out of every answer**, so the page never sees a token.
- **CI: a fork's branch named `claude/…` is tested like any other pull request** (found in Clauder's audit).
- `CLAUDE.md` now names `people.googleapis.com` (contacts, read only), which the apps used and
  `PRIVACY.md` described already.


## 2026-12-24: No time on the blocks of the hour grid

Blocks in Dag, 3 dagen and Week no longer show their time (Wim): the hours beside the grid already do,
and the title gets the room, wrapped over as many lines as fit. Events, time slots, planned tasks and
routines alike, on the phone, the PC and the website. Week is included, so Planning is the only
view that shows times (the phone's Week already left them out). Two times stay: the one a block shows while its
end is dragged, and a task's own time inside a time slot or meeting, which the grid can't show.
Screen readers still hear every time.

## 2026-12-24: More items a day in the phone's Maand, the timer bar folds to a pill

Wim wanted Maand on the phone to show about as many items a day as Google Calendar's month, without scrolling it and without
shrinking the Taken sheet. The chips are now 14dp high with 1dp between them (16dp and 2dp before), the day number takes
less room and the strip kept free under the last week is gone: about five items a day in a month of five weeks, three
before. Maand keeps showing only the weeks it needs (Wim chose this over always six weeks with four items). The website under
600 px gets the same chips; the PC layout stays.

The room under the calendar came from the timer bar. On a phone it now folds to a pill beside "+" when the calendar scrolls, and
a tap opens it again. The same goes for Taken, Routines and Tijd, so the timer behaves alike everywhere. Maand doesn't
scroll, so there it starts as a pill. The PC and the website have the timer in the top bar and need no pill.

## 2026-12-24: Maand on the phone scrolls up and down, the timer's pill is gone

"+" and the timer bar lay over the last week of Maand, and folding the timer to a pill (earlier today) was a way around that. Wim
chose to let the months scroll vertically instead, so any week can be moved clear, and the pill is gone from every tab.

The weeks are one endless list rather than a page per month: with pages the last week would still end under the
buttons. The title follows the month in the middle. The list has no top, so Maand has no pull to refresh; changes come
in by themselves, and Week, 3 dagen and Dag still have it. The sideways swipe is gone. The PC and the website keep one
month at a time: nothing covers the last week there.

## 2026-12-24: A snoozed reminder shown again keeps its bundle

Wim: with his app Snoozer on, Planner's routine notifications appeared empty. The mistake was Planner's
and holds for anything that snoozes a notification, also Android's own Snooze: Android hides the reminder with its
bundle's summary and doesn't tell Planner. Each time Planner's process started it took the
reminder for lost and showed it again: Android only updated the hidden reminder, but the summary had a
new key and showed alone, an empty "Routines". Once the snooze ends the reminder itself must be back,
not only that header (Wim). Planner now keeps in which bundle each reminder went
(`planner_alarms`, on the device only) and shows it again in that one. A snoozed reminder that is ticked
off, or replaced by the next "Blijven herinneren" one, goes with its summary, so neither comes back
later. Nothing in Planner knows about Snoozer; Snoozer itself now also removes empty headers, of any
app. Rejected: no summary for a single reminder (Android 16 and later then make their own bundle,
with the app icon).

The test on Android 17 showed a second cause: of several reminders taken away at once, each still saw the
others (Android removes them a moment later), so none took the summary along and it stayed, empty.
Planner now leaves out what it just took away (`NotifyGroups.Leaving`).

## 2026-12-25: No Wear OS dismissal id on the phone's reminders; a reminder nobody saw is never dropped on a guess

Wim: a snoozed routine reminder didn't come back, first with an empty "Routines" header in its place and
after 3.18.1 with nothing at all. With the real Snoozer on an Android 17 emulator without a watch every
reminder came back, so snoozing itself works. The phone's notification carried a Wear OS dismissal
id, and Wear OS removes a notification that comes back with an id it knows as dismissed
(2026-12-20). A snooze by Android or another app brings back the very same notification, so with the same
id. The most likely cause; an emulator without a paired watch can't show it. The header has no such
id and stayed. The phone's reminders no longer have one: since 2026-12-18 the phone and watch apps tell
each other what was taken away. Consequence: the watch keeps its own copy while the phone's is hidden.

3.18.1 also took a snoozed reminder away where nobody had seen it: when the watch said its copy was
dismissed, and when its routine or task couldn't be found at that moment. Now a snoozed reminder goes
only when all it is about was surely done or skipped, or a newer reminder of the same routine moment took
its place. Rather one reminder too many than one missed.

## 2026-12-27: One occurrence of a repeating Google task can be ticked off ahead of its day

Wim: "Het hele punt is toch dat ik een terugkerende taak van morgen niet kan afvinken?" The Tasks API
gives only the current occurrence of a repeating task; a coming one is known only to Google's
sync service, and since 2026-12-04 Planner showed it read-only because a wrong write could damage the
series. That was a judgement, never tested. Google Tasks doesn't show a coming occurrence either,
so "tick it off there" was no way out. Every occurrence is its own task there with its own id,
so the server now changes only the done field of that one task (`PUT /gtasktimes/done`, the same kind of write
as the deadline). It then reads Google back: the occurrence must be done, and every later one of the series still
open on its day and time; else the app says so instead of "Taak voltooid". Ongedaan maken opens it again.
The write follows the layout read and the deadline write; it was not seen from Google's own app, so
the first tick on a real series is the real test. Changing, moving and deleting these tasks stay in
Google, and the panel names Google Calendar for it, which does show coming occurrences.

## 2026-12-27: Repeating Google tasks: right on the screen at once

The owner tried ticking off a coming occurrence (above) on a real account: it works, and Google held
everything correctly. Two things lagged on the screen.

- **A new repeating task stood there as a whole day first.** The Tasks API gives a new task at once, but
  without its time; Google's times are read at most every 5 minutes. A load that finds an open task
  those times don't know now reads them once more before showing it, one read for all lists together. At
  most 3 times for the same task: a task of an account without Google Tasks (advanced) is never in them.
- **After a tick the list followed late.** The next occurrence of the series now shows from the times
  already read, without waiting for the next load. On the PC and the website the ticked one leaves the
  screen before Google answers, as on the phone, and comes back with the reason when Google refuses.

## 2026-12-27: Maand on the phone opens with the current week on the second row

Wim asked for one fixed place: the current week is always the second row, when Maand opens and after Vandaag.
Before, the week with the 1st was at the top and today moved down the screen as the month went on. Late in the month
the next month is then in the middle of the screen; the title still names today's month until the weeks are
scrolled. Choosing Maand from another view in today's month goes to the same place; Back from a tapped day still finds
the weeks as they were, and another month still opens on its first week. The PC and the website show
one month at a time, so nothing changes there.

## 2026-12-27: A lower folded sheet, and the night under the hours

Two choices by Wim from mockups, both about the bottom of Kalender on the phone.

- **The folded sheet is 72dp instead of 96dp.** Only empty room went; the handle, the project chips and the
  filter stay, at the same size. A strip with only the handle (28dp) was turned down: dragging a project chip
  would take a step more every time.
- **The hours run on after midnight.** Under 24:00 was an empty strip of 88dp, so the last hours scroll clear
  of "+" and the timer. It looked unfinished, most of all without a timer. Leaving it out would put "+" over
  Saturday's and Sunday's last hours in Week for good. It now shows the next day's first hours, tinted. They are
  the real items: a tap opens one, and a tap on a free place or a drop counts on that next day.
- The PC and the website keep their grid to 24:00: nothing floats over it there, so there was no strip.

## 2026-12-27: Entries of a routine's history can be deleted, and a clearer tick circle

Until now only the moment a routine was opened on could be taken back. Every entry of the history now has a
delete button (phone, PC and website), at once with Ongedaan maken as every reversible action. Undo restores
the same Notion page instead of making a new one, so "Gedaan om 19:56" stays right. Entries from Health
Connect can't be deleted here (Wim).

The circle keeps ticking the next moment, also hours ahead: limiting it to a moment that is due was
proposed and dropped, as Wim sometimes finishes earlier. What changed is what it says: the message names
the time when a routine has several a day, everything skipped shows a cross instead of a check, and a
counted routine at its goal shows the check in the apps as it did on the widgets and the watch.
A −1 button was dropped too: deleting the day's entry covers it.

## 2026-12-28: A new Google task can get a deadline

The new-task form had no deadline for a Google Tasks list, although an open Google task's deadline can be
set since 2026-12-06. Wim, the day after Notities was added for the same reason: what can be filled in on an
open task belongs on the form for a new one too. Compared field by field, the deadline was the last one missing.

- The Tasks API ignores a deadline, so the task is made first and its time and deadline follow through Google
  Tasks (advanced), one after the other. A failure is told; the task stays.
- The form shows the deadline (and a time) only when the list's own Google account is connected. Until now any
  connected account was enough, so in another account's list a time could be picked that Google then refused.
- "Nieuwe taak" on the watch asks one day; for Google Tasks it stays the planning, as before.

## 2026-12-28: Every task source has the same Planning and Deadline drop-downs

Notion had two drop-downs, ClickUp "De datum is" and Google Tasks nothing. Wim asked for the same two
everywhere, with one line under each that says where the date shows, and an extra choice "Enkel in
Planner". He approved a mockup of it. The rules are in `docs/planner-spec.md`, "Task sources, one model".

- "Geen" now means the tasks don't show there at all (Wim). In Notion a missing planning used to mean that
  Planner kept it: such sources became "Enkel in Planner", so nothing changes for them.
- Both "Geen" is impossible (Wim), and so is a planning kept in Planner without a deadline: a new task
  would show nowhere until it is planned, which can only be done where it shows.
- This revises three earlier choices. Planner may now keep a deadline too, not only a planning (2026-12-04),
  when the user chooses that. Google's date may be the deadline again (2026-12-05 made it always the
  planning). ClickUp's start date can be used and is then written (2026-11-28: never).
- The synced documents grow by optional keys only: `planFrom` / `dueFrom` on a source and `deadlines` in
  `planning`. `dateIs` is still written, so an older version of the app keeps working, though it doesn't show a
  deadline kept in Planner.
- Writing ClickUp's start date is tested with imitated answers only, not on a real task.

## 2026-12-28: A phone on its side gets the rail

The top bar, the folded tasks and the navigation bar left about 100 dp of a small phone's height for the calendar, too little
for the list or the month. A window under 480 dp high and at least 560 dp wide now has the layout of a tablet, as Material advises
for low windows. Upright nothing changes.

## 2026-12-28: Search, expired sign-ins and moved series work the same on the PC and the phone

- **Search** finds a task by its title and its project, and an event by its title, place and description, without minding accents.
  Titles that begin with what was typed come first, then the nearest in time.
- **An expired Notion sign-in** keeps the routines that were loaded, with the reason above them, as Tijd does. Only disconnecting
  the account takes them away.
- **A series every two or more weeks on several days**, moved over the border of the week, also moves the day its week begins on
  (`WKST`), so its days stay together in one week.
- **After midnight** the phone plans the reminders again, and with them draws the widgets of the new day, without a network too.

## 2026-12-28: Signing in on Android with an account that isn't on the phone

The account window of Google Play services lists only the accounts on the phone, so another Google account could
not sign in on the welcome screen. It keeps the one-tap button and gets "Ander account gebruiken" under it, which
opens the browser sign-in, where Google takes any account. Everywhere else (Settings, "Sign in again", the PC and
the website) signing in already goes through the browser, with Google's account chooser.

## 2026-12-29: All-day events as slim events, and the feedback on the new calendar

Wim's round of feedback on the calendar of v3.29.0, in one change for the phone, the watch, the widgets, the PC and the website. The rules are
in `docs/planner-spec.md` ("All-day events", "Icons", "Week row", "A status per occurrence").

- **The Compact setting is gone** (2026-12-09). Its icons bothered him: an all-day event now looks like a normal one, only slimmer,
  in the order of the calendars. The old keys stay in the synced settings, unread, so older versions keep working.
- **Logged time left the calendar** (2026-12-03): it took too much room and Tijd shows it.
- **An icon only where it tells things apart**: solid without an icon is an appointment, solid with the list icon a time slot, dashed a task
  or, with its own icon, a routine. Four looks from two signs, so the many appointments stay quiet.
- **All-day events make room first**, a line at a time by the space there is, in Maand and the widgets: four of them pushed every appointment
  off a small widget. A fixed single line was built first and dropped: a tall widget has the room.
  The list widgets fold only when that brings something else into view: the first version fitted whole days, and showed "+2" on an evening
  without any appointment left.
- **A routine has no status, each occurrence has.** The next one is on top with Gedaan and Overslaan, past ones have their status in the history, missed ones too. Missed is still not stored.
- **Views run Maand, Week, 3 dagen, Dag, Planning** everywhere (2026-12-16 had Planning first). On the phone the week row is in Dag and
  Planning only, and is the fold-out month folded to one line.
- **Taps beside the phone's floating toolbar do nothing.** Material's guidelines have no rule for the space around a floating toolbar; Android's accessibility
  advice is 48dp targets with 8dp between them, so that is what is kept free.
- **An event with times over several days is a slim line per day**: Planning drew it at full height on each of its days with
  "19:30–19:00", which was true for none of them. Item heights in Planning stay stepped (44 at least, 17 per hour, 112 at most), not in
  proportion: an hour in true proportion to a workday would be unreadable or fill the screen.
- **One refresh animation at a time** (phone): both the button in the bar and the list's pull indicator moved on every refresh, also on a
  background load of the routines. Now the list only shows a pull, the button the rest.

## 2026-12-30: A widget's list stops before it gets too heavy

Wim: the Planning widget keeps disappearing regularly, also after the redraw at unlock (2026-12-20). Android hands a widget
to the home screen in one message, with every row of its list in it, once for each size the launcher keeps (two on a phone).
A message over about half a megabyte is dropped, and Android then also stops sending that home screen the updates of its widgets until it
starts listening again. A row weighs 3 to 5 KB, so some 60 rows in two weeks were enough. On the emulator, 5 extra
appointments a day gave 802 KB and Android's log said "Widget host dead"; 12 a day could not be sent at all.

`WidgetBudget` now stops the lists of Planning, Agenda en taken, Taken and Routines at 400 KB over all sizes, with "+N more" as
the last line, which opens the app. Agenda en taken gives its tasks at most half. The redraw at unlock stays: it costs next
to nothing and covers a list dropped by the home screen itself. Whether this was all of what Wim saw is only known
from their phone. Rejected: fewer days for everyone (a quiet two weeks fits whole) and loading rows from a service (it wakes the app on scroll).

## 2026-12-30: Visual review of the app and the website

Report: `docs/audit/2026-12-30-visual/report.md`. The choices in it:

- **On a narrow window the list under the calendar starts folded** (website and a small PC window), as on the phone. Whoever opens it
  finds it open the next time, on that device.
- **One border per card, neutral bins in rows** on the PC and website (`docs/design.md`, "Cards, rows and names").
- **The routine form on the phone uses the rows of the other forms**, without boxed text fields. The settings keep their own row, with the value under the name.
- **Pictures of every screen** can be made on emulators with one run (`looks`, `docs/testing.md`), for a review like this one.

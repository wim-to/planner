# Usage guide

Planner on Windows and at https://planner.wim.to. The screens are in Dutch by default; **Instellingen › Weergave › Taal** offers Systeem (the language of Windows, the browser or the phone; English when Planner doesn't have it), Nederlands, English, Français, Deutsch, Español and Italiano. The labels below are the Dutch ones.

## 1. First start

1. Open https://planner.wim.to, or install Planner from the [latest release](https://github.com/wim-to/planner/releases/latest) and start it.
2. The setup walks through four steps; **Overslaan** skips a step, and everything can be changed later in **Instellingen**:
   - **Google**: sign in. Planner needs your calendars.
   - **Je agenda’s**: tick the calendars to show.
   - **Je taken**: connect Notion, ClickUp or both. In Notion, choose the pages and databases Planner may use.
   - **Je eerste project**: a name, a colour, the calendar for its time slots and a task source (a Notion database or a ClickUp list).
3. Already use Planner on another device? Sign in with the same Google account: your settings come along and the rest of the setup is skipped.

## 2. The calendar

- There are no tabs: the calendar always shows, with one list beside it (on a phone, under it): **Taken** or **Routines**. The list has three sizes. Shut, you see only the two buttons. Open, it is a short list to drag from into the calendar. Full, it is the whole board with the period, the summary and the filter; the calendar then shrinks to a Planning column (on a phone the list covers it). Click the button of the list you are in, or the arrow next to the buttons, to make it larger; the arrow (on a phone also Back) makes it smaller. The running timer shows all the time.
- Under the list's buttons a quick switch groups it: Taken by **Deadline** or **Project**, Routines by **Periode** or **Categorie**. Each list remembers its choice.
- Half open, **Taken** and **Routines** are two toggles of one list: with both on you see your tasks and routines together, a routine in the group of its period (or, by **Project**, under its project). Turn one off to see only the other.
- **Tijd** is a page of its own: the chart icon in the top bar opens it, the arrow back (or Back on a phone) returns to the calendar. It shows the time you registered per project, for a quick look; invoicing stays in Notion.
- **Instellingen** open from the account icon at the end of the top bar. It shows your Google
  profile photo (or your first letter when you have none).
- **Kleur per takenbron**: in **Instellingen** › a project › **Takenbronnen**, each source has a **Kleur** row. Pick a colour and that source's tasks show in it; choose **Zoals het project** to use the project's colour again.
- **Privé** (for presenting): switch **Privé** on in a project's page or a calendar's page in **Instellingen**. An eye button then shows in the top bar: press it and, on this device only, the calendar shows those items as **Privé** without details (they don't open), and Taken, Routines, search and Tijd leave them out. Press it again to show everything. Widgets, the watch and notifications stay as they are.
- The calendar's filter also lists your routine categories: untick one (for example Medicatie) and its routines leave the calendar; they stay in the Routines list and their reminders still come.
- **Weekdoel**: in **Instellingen**, on a project's **Tijdregistratie** page, you can give a project a number of hours per week. With **Deze week** chosen, Tijd shows per project how much you tracked of the goal, how much is still **te presteren** and how much of that is still **in te plannen** (projecttijd you already planned for the rest of the week is taken off). Taken grouped per **Project** shows the same under each project's name. Plan projecttijd with **+** › **Projecttijd**: the form tells you how much of the goal is left to plan after it. Every project has a calendar for its projecttijd (**Instellingen**, the project's page); until you choose one it is your main Google calendar.
- **Dag**, **3 dagen**, **Week**, **Maand**, **Planning** at the top (on a phone, a list). **Vandaag** and the arrows move through time. Click the period title to fold out the months (not in Maand, which already shows it) and pick a day: as many months side by side as the window is wide, starting with the month you are in. Today has a ring, the chosen day is filled and the days on screen (the week, the three days) lie on a band. On a phone, Taken folds down to its tabs while the month is open; tap Taken or Tijd to open it again.
- **Planning** lists the days from the chosen day, like Google Calendar's schedule; scroll down or up and it keeps going. Longer appointments are taller. Days without anything are left out.
- Appointments show an icon for their kind: a plain appointment, a meeting with guests, or a time slot with its tasks listed.
- Click an appointment to open it on the right: change the title, time and calendar, answer an invitation (**Ja**, **Nee**, **Misschien**: confirm with **Versturen**, which sends the answer and saves your other changes too), or **Deelnemen** to join the video call. Drag it to move it to another time or day.
- The map button beside an appointment's **Locatie** opens the place in Google Maps (also on the phone, and a tap on the place on the watch).
- **Herinneringen** in an appointment (new or existing, on the PC, the website and the phone) shows the calendar's standard reminders; remove one or pick **Herinnering toevoegen** to give this appointment its own, as in Google Calendar (they show there too). **Standaard gebruiken** goes back to the calendar's. Works on invitations too: the organizer never sees it.
- **+** at the top opens **Nieuw**, with **Afspraak**, **Projecttijd**, **Taak**, **Routine** and **Timer** as tabs at the top; it opens on **Afspraak** (on the **Taken** tab on **Taak**, on **Tijd** on **Timer**). Clicking or dragging over an empty part of the calendar opens the same panel with that time filled in. A right-click on a free time, the all-day row or a day in **Maand** does the same (not in **Planning**).
- In **Maand**, click anywhere on a day (not on an item) to open that day.
- When a change would e-mail the guests of a meeting, Planner asks first (**Genodigden verwittigen?**).
- A repeating appointment asks whether a change is for this one, this and the following ones, or all of them.
- After most changes a bar shows **Ongedaan maken** for a few seconds.

## 3. Tasks and time slots

- Next to the calendar (on a phone, the panel at the bottom) and in the **Taken** tab you find the open tasks of your projects, grouped by deadline: **Te laat**, **Vandaag**, **Morgen**, **Rest van deze week**, **Volgende week**, **Over twee weken**, **Rest van deze maand**, **Volgende maand**, **Later** and **Zonder deadline** (sorted by planning: planned tasks first, by date and time). **Niet ingepland** at the top of Taken (and in its filter) shows only the tasks you still have to plan, also those whose planned day is past; **Alle** shows every task again. An open task stays on its planned day: it does not fade when its time is over, and a time slot or meeting with open tasks stays bright until the end of its day; after that day they turn pale. A planned task without a deadline that is not done when its day is over also shows at the top of today in the calendar and the widgets, with its old day in red, until you tick it off or plan it again. A task with a deadline stays only on its own day and in Taken.
- The filter button of **Taken** also filters on status, priority, tags, people and other properties, on a **Datum** (deadline or planning: this week, next week, between two days, …), and **Groeperen** shows the tasks per deadline or per project. Complete tasks of sources where **Alleen onvoltooide taken** is off show when you tick their status in the status filter (Google Tasks: **Voltooid**). **Wissen** in the filter puts every filter back at its start.
- **Drag a task into the calendar** to plan it (in **Maand**: onto a day, for the whole day). In **Planning** tasks, routines and appointments drag as in **Dag** and **Week**: onto another day (something planned at a time keeps its time; otherwise for the whole day), onto a time slot or meeting, or back to **Taken** or **Routines**. Hold it near the top or bottom of the list to scroll on. While you drag, the time slots and meetings it can go into are outlined. Where the planning goes depends on the task source: if it has a planning date, it is written there; if it only has a deadline, Planner keeps the planning itself.
- **Task sources** (**Instellingen › Projecten › Bewerken**): for a Notion database choose which date property is the **Planning** and which the **Deadline** (or **Geen**). A ClickUp list or Google Tasks list has one date: choose whether it is the deadline or the planning. A source with only a planning shows its tasks in the calendar only. **Alleen taken die aan mij toegewezen zijn** limits a Notion database or ClickUp source to your own tasks. Switch off **Alleen onvoltooide taken** to also load complete tasks (Notion: those changed in the last 90 days).
- **Drag a task onto a time slot** to add it to that slot, or onto a meeting to link it. A time slot lists its tasks in order; reorder or remove them in its panel.
- Click a task to open it: status, deadline, planning, and a link to open it in Notion, ClickUp or Google Tasks. Select, multi-select and people fields are dropdowns: tick as many as you like in a multi-select or people list. A person Planner has no name for shows as **Onbekend**. A Google Tasks task also has **Notities** and **Voltooid** (undo opens it again), and its deadline from Google Tasks; you can change that deadline (a day) when **Echte uren van Google Tasks (geavanceerd)** is on, except on a repeating task. **Verwijderen** deletes any task (it asks first); a Notion page goes to Notion's trash.
- **Google Tasks**: in **Instellingen**, a project's **Google Tasks-lijst toevoegen** adds one of your Google Tasks lists as a task source; it uses your Google sign-in. A sign-in from before Google Tasks support shows **Opnieuw aanmelden**: sign in to Google once more.

## 4. Tracking time

- Press ▶ next to a task to start a timer for it at once, ▶ in a task's panel to open the new-timer form with the task filled in, or **+ › Timer** for a new one. Forgot to start it? Change **Starttijd**, which shows the current time (a time later than now is yesterday). It is a row in the project's Notion time-tracking database, the same as Time Tracker for Notion, so a timer started in either app shows in both.
- The running timer is shown at the top; ■ stops it. Click it to change its description, start time or extra fields, or fill in **Eindtijd**, next to **Starttijd**, to stop it at an earlier time (empty, shown as **Nu**: now; a time before the start is the next day). The stop is rounded the same way as a normal stop. If the project asks for a description, Planner asks for it at stop. **Timer weggooien** cancels a running timer, also when required fields are empty.
- Changes to a running timer save by themselves: the description shortly after you stop typing (Enter or clicking elsewhere saves at once), the start time and the extra fields a moment after a change. If **Eindtijd** is before the start, Planner asks **Bedoel je de volgende dag?**
- Without a description, the Notion page is named after the start date (for example 28/11/2026); Planner shows such a timer without a description.
- A stop rounds the start and the end to the nearest step of the project's rounding (half up), at least one step long.
- If the timer was stopped on another device, Planner says **Timer is op een ander apparaat gestopt.** If its Notion page was deleted, **Pagina niet gevonden in Notion** explains what to do. If a stop fails for another reason, the message has **Opnieuw proberen**.
- **Nieuwe timer** picks the project you used last on this device.
- The **Tijd** tab shows a column per project with what you tracked in the period you pick with **Deze week**, **Deze maand** or **Altijd** at the top, and the totals; the same three choices and two days of your own (**Aangepast**) are in the filter. Click an entry to edit it; ▶ starts a new timer with the same description, task and extra fields; the other buttons stop it, open it in Notion or Toggl, or delete it. The filter button also filters on Toggl tags, billable and the extra fields. If the project's time database has an invoiced status (pick it under **Status na facturatie** in the project's settings), the filter has **Gefactureerde registraties tonen**: switch it off to see only what still has to be invoiced. **Voltooide registraties meteen als gefactureerd markeren** gives every stopped timer the invoiced status at once.
- If more than one timer runs (for example one started on another device), **Lopende timers** (Windows: in the mini timer; Android: on top of Tijd) lists them all with stop, open in Notion and delete. Click one (**Hier verdergaan**) to make it the timer this device shows and stops.
- The refresh button in the top bar loads everything again straight away (Planner also does this every minute).
- **Mini-timer** (Windows only): the button in the top bar or **Mini-timer** in the tray menu shrinks Planner to a small window with only the timer, Lopende timers and Recent. The button at the top goes back to the full window. It stays above other windows unless you turn off **Mini-timer altijd bovenop** under **Instellingen › Windows**.
- Set up time tracking per project: **Instellingen › Projecten › Bewerken › Tijdregistratie**, then choose the database. Planner fills in its fields (date, status, running and stopped value, and the optional task link; the description is always the database's title); change any of them later in the same box. Also set rounding, whether a title is required ("Titel verplicht", the first setting) and whether a timer needs a linked task ("Verplicht" next to Koppeling met de taak).
- **Toggl Track instead of Notion**: in the same box choose **Toggl Track**, paste your API token (in Toggl: Profile › API Token) and press **Verbinden**. Then pick the **Werkruimte** and the **Bereik**: the whole workspace, one **Klant** or one **Project** (always your own entries). Toggl entries show in the calendar's time lane and the **Tijd** tab like Notion entries. Start a Toggl timer with **+ › Timer** (choose the project, then the Toggl project, task and **Factureerbaar**), stop it in the top bar, and edit or delete an entry by clicking it. The key works for every project and every device signed in with the same Google account; **Instellingen › Accounts › Toggl Track › Loskoppelen** removes it everywhere. Toggl allows only a few requests an hour on its free plan, so Planner refreshes Toggl entries at most every 5 minutes.
- **Extra velden** (in the same box, up to five): other properties of the time database to fill in with every timer, such as a tag, a number, a person or a link to another database. **Veld toevoegen** adds one; tick **Verplicht** to make it required, and give it a **Standaardwaarde** to fill it in for every new timer. A required link with only one open page to choose from is filled in by itself. An "opdracht" link from before is now one of these fields. They show on the new-timer form, in the timer panel and, for required ones that are still empty, when you stop. A required field that is empty stops **Stop** until it is filled in (Stop in the tray or the phone's notification opens Planner for it). The same fields show in Time Tracker for Notion.

## 5. Search and keyboard

- **Ctrl+K** or **/** searches tasks and appointments.
- **D**, **X**, **W**, **M** switch to day, 3 days, week, month; **T** goes to today; **J** / **K** (or the arrow keys) move forward and back; **N** opens **+**; **Esc** closes a panel; **?** shows the list.

## 6. Settings

Settings open on a list of their pages; each row shows what is set there now. Choose a page to open it; the arrow at the top (or Esc on the PC, back on the phone) returns to the list.

- **Accounts**: connect or disconnect (**Loskoppelen**) Google, Notion and ClickUp. **Pagina's kiezen** (Notion) opens Notion's page picker again, to share more databases with Planner.
- **Agenda's**: which calendars to show (the switch on each row). Tap a calendar for its own page: its colour (Google Calendar's colours, or any other), **Compact tonen** (its all-day items become an icon at the date instead of a row) with a choice of icon, and for your own calendar whether **Afwezig** and **Werklocatie** show that way too. Every calendar stays under its own account; compact ones show their icon and "Compact". **Volgorde** at the top opens one list of all accounts: under **Agenda's** you set the order of your calendars (used in lists, the filter and when you pick a calendar), under **Compact** the order of the icons in every view, widget and on the watch. Drag the handle on the phone, use the arrows on the PC; **Klaar** goes back.
- **Projects** › a project › **Time slots**: the Google calendar this project's time slots are saved in (projects can share one) and whether they show as busy or free.
- **Agenda** (the filter button in the calendar's toolbar) hides calendars and projects; it shows a dot while something is hidden.
- **Projecten**: name, colour, task sources and time tracking per project; order with the arrows.
- **Weergave**: theme, language, first day of the week, default view, the hours a day shows, **Datumnotatie** (DD/MM/YYYY, MM/DD/YYYY or YYYY-MM-DD) and **Tijdnotatie** (24 uur or 12 uur, for example 02:05 PM), the same choices as Time Tracker for Notion. Every date and time field follows them: type a date in that order (4/12 is enough for this year) or pick it with the calendar button, and type a time as 9, 930, 9:30 or 2 pm (the up and down arrows move it). **Toon "Openen in Notion"** and **Toon verwijderen** hide those buttons on time entries when turned off.
- **Meldingen**: reminders for appointments (from Google Calendar), for planned tasks and deadlines (how long before, and at what time for whole-day items), and when a timer runs for many hours. On the website reminders only come while Planner is open in the browser.
- **Agendasynchronisatie** (not on a phone): copies appointments from source calendars into a destination calendar, also while no app is open. Per source: full, private (only "busy") or custom (title, description, location, colour, availability, extra time before and after). **Automatisch synchroniseren** sets how often; **Nu synchroniseren** runs it straight away and reports "N nieuw, N bijgewerkt, N verwijderd". **Kopieën wissen** removes all copies Planner made in a destination calendar. If Google asks to sign in again, press **Opnieuw aanzetten**.
- **Windows** (Windows only): **Start bij aanmelden** (also in the tray menu) and **Mini-timer altijd bovenop** (this PC only). Closing the window keeps Planner in the tray next to the clock, with the timer. While a timer runs, the tray icon takes the project's colour.
- **Back-up**: export or import your settings as a file.

Settings are the same on every device you sign in on with the same Google account.

## 7. Troubleshooting

- **A Notion database is missing:** share it in Notion with the connection "Planner" (Notion page › ••• › Connections).
- **"Aanmelding verlopen" on an account:** the sign-in expired or was revoked; press **Opnieuw verbinden**.
- **Reminders don't show on the website:** allow notifications for planner.wim.to in the browser's site settings.

## Android

The Android app works like the website and Windows, with these differences:

- There is no bar at the bottom. The list (**Taken**, **Tijd**, **Routines**) is a sheet at the bottom of the calendar: pull it up for the short list, tap the chosen button or the arrow for the full list, Back to go down again. While you drag something out of the list, let go on the folded list to cancel. On a tablet or a wide phone in landscape it is a pane next to the calendar.
- **Plan a task:** touch and hold it, then drag it into the calendar, onto a time slot or meeting, or
  back onto Tasks. A task inside a slot or meeting can be dragged out the same way. In Planning,
  hold a task, routine or appointment and drop it on another day (it keeps its time) or on a slot
  or meeting; near the top or bottom of the list it scrolls on.
- **Another day or week:** swipe the calendar left or right, or tap the month at the top to fold
  out the months (one on a phone, more on a tablet or a phone turned sideways) and tap a day (Taken folds down while it is open; not in the month view, which is the month already). The buttons under the top bar switch between Dag, 3 dagen, Week, Maand and
  Planning; they slide away while Taken is pulled up.
- **Month view:** each day shows as many items as fit, then **+N meer**; tap a day to open it in
  Dag or Planning (whichever you used last), and Back to return to the month. Hold a day (also on
  an item) to make something new for that whole day. Drag a task from Taken onto a day to plan it
  for that day; items already in the month don't move there (open them or use Dag or Week).
- **New:** the + button offers Afspraak, Projecttijd, Taak, Routine and Timer. Tapping an empty spot in the calendar
  makes a new event there. The
  timer button at the top starts a new timer. Pull down to refresh.
- **Timer:** a new timer shows the current time as **Starttijd**; change it if you started earlier. Tap the timer bar to change the
  description, extra fields, date or **Start**, or to set **Einde** (empty: now) to stop it at that time;
  **Stoppen** saves and stops, **Timer weggooien** throws the timer away without recording it.
  The project's extra fields show in the same places as on the PC.
- **Tijd** (the third tab): a block per project with the entries of the chosen period (**Week**,
  **Maand** or **Aangepast**) and the totals, each with ▶ or stop. **Lopende timers** shows on top
  when more than one runs (tap one to continue it on this phone). A new timer is made with the +
  button. The filter's **Gefactureerde registraties tonen** (only when a project has an invoiced
  status) hides what is already invoiced, as on the PC.
  A stopped entry's dialog has ▶ too.
- **Dynamische kleuren** (Settings › Weergave, Android 12 and later, this phone only): the app takes
  the colours of your wallpaper. Off by default.
- **Empty Tasks:** without a task source, **Projecten instellen** opens the settings; when a source
  failed to load, **Opnieuw proberen** tries again; otherwise **Nieuwe taak** adds one.
- **Meetings:** **Taak koppelen** in a meeting links a task to it, the same as dragging it onto the
  meeting.
- **Meeting notes:** in **Instellingen › Kalender › Vergaderverslagen** (or on a project's own page), a project's **Vergaderverslagen** names a Notion database.
  An appointment of that project then has **Verslag**: **Verslag koppelen** picks a note from that
  database (that day's first), **Nieuw verslag** makes one with the title, date and guests. Tap the
  note to open it in Notion; × unlinks it. The same on the PC and the website.
- **Colours:** projects and calendars use Google Calendar's colours; **Andere kleur** picks any colour.
- **Share to Planner:** in another app, share a link or text and pick Planner. It becomes a new task;
  choose the project, a deadline and, if you like, when to plan it.
- **Notifications:** the first start asks to allow them. The running timer stays in the
  notifications with **Stop**, also with the app closed, and shows on the lock screen. Reminders follow Settings › Meldingen; if
  the phone does not allow exact alarms, Settings shows a row to allow them (otherwise reminders can
  be a few minutes late).
- **Widgets:** touch and hold the home screen, choose Widgets and look for Planner: Planning
  (everything in the next two weeks, one list that scrolls),
  Agenda en taken (the coming days with the tasks due today; from four cells wide side by side, each column scrolling), Taken, Nu (the running timer, or
  start one), Dag (today as a timeline), Week, Tijd (time worked today and this week) and Maand.
  Tap a widget's title to open the app. The Taken widget shows the tasks that Taken shows with its
  filters (Filteren on the Taken tab). Tasks are ticked off in the app, not on a widget.

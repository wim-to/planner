# Usage guide

Planner on Windows and at https://planner.wim.to. The screens are in Dutch by default (English under **Instellingen › Weergave › Taal**); the labels below are the Dutch ones.

## 1. First start

1. Open https://planner.wim.to, or install Planner from the [latest release](https://github.com/wimvdon/planner/releases/latest) and start it.
2. The setup walks through five steps; **Overslaan** skips a step, and everything can be changed later in **Instellingen**:
   - **Google**: sign in. Planner needs your calendars.
   - **Welke agenda's wil je zien?**: tick the calendars to show.
   - **Agenda voor tijdsloten**: a separate calendar (for example "Planner") for time slots, so they stay apart from your appointments.
   - **Waar staan je taken?**: connect Notion, ClickUp or both. In Notion, choose the pages and databases Planner may use.
   - **Je eerste project**: a name, a colour and a task source (a Notion database or a ClickUp list).

## 2. The calendar

- **Dag**, **3 dagen**, **Week**, **Maand** at the top (on a phone, a list). **Vandaag** and the arrows move through time.
- Appointments show an icon for their kind: a plain appointment, a meeting with guests, or a time slot with its tasks listed.
- Click an appointment to open it on the right: change the title, time and calendar, answer an invitation (**Ja**, **Nee**, **Misschien**), or **Deelnemen** to join the video call. Drag it to move it to another time or day.
- **+** at the top makes a new appointment, time slot or time entry. Dragging with the mouse over an empty part of the calendar does the same for that time.
- When a change would e-mail the guests of a meeting, Planner asks first (**Genodigden verwittigen?**).
- A repeating appointment asks whether a change is for this one, this and the following ones, or all of them.
- After most changes a bar shows **Ongedaan maken** for a few seconds.

## 3. Tasks and time slots

- The **Taken** tab on the right (on a phone, the panel at the bottom) lists the open tasks of your projects, grouped by deadline: **Te laat**, today, the coming days, **Volgende week**, **Later**, **Zonder deadline**.
- **Drag a task into the calendar** to plan it. For Notion the planning date is written to the task; for ClickUp it is kept in Planner (ClickUp only gets the deadline and status).
- **Drag a task onto a time slot** to add it to that slot, or onto a meeting to link it. A time slot lists its tasks in order; reorder or remove them in its panel.
- Click a task to open it: status, deadline, planning, and a link to open it in Notion or ClickUp.

## 4. Tracking time

- Press ▶ next to a task, or **Nieuwe timer** in the **Tijd** tab, to start a timer. It is a row in the project's Notion time-tracking database, the same as Time Tracker for Notion, so a timer started in either app shows in both.
- The running timer is shown at the top; ■ stops it. If the project asks for a description, Planner asks for it at stop.
- The **Tijd** tab shows what you tracked per day.
- Set up time tracking per project: **Instellingen › Projecten › Bewerken › Tijdregistratie**, then choose the database, rounding and whether a description is required.

## 5. Search and keyboard

- **Ctrl+K** or **/** searches tasks and appointments.
- **D**, **X**, **W**, **M** switch to day, 3 days, week, month; **T** goes to today; **J** / **K** (or the arrow keys) move forward and back; **N** makes a new appointment; **Esc** closes a panel; **?** shows the list.

## 6. Settings

- **Accounts**: connect or disconnect (**Loskoppelen**) Google, Notion and ClickUp.
- **Agenda's**: which calendars to show, their colours, and the calendar for time slots.
- **Projecten**: name, colour, task sources and time tracking per project; order with the arrows.
- **Weergave**: theme, language, first day of the week, default view, the hours a day shows.
- **Meldingen**: reminders for appointments (from Google Calendar), for planned tasks and deadlines (how long before, and at what time for whole-day items), and when a timer runs for many hours. On the website reminders only come while Planner is open in the browser.
- **Agendasynchronisatie** (not on a phone): copies appointments from source calendars into a destination calendar, also while no app is open. Per source: full, private (only "busy") or custom (title, description, location, colour, availability, extra time before and after). **Automatisch synchroniseren** sets how often; **Nu synchroniseren** runs it straight away and reports "N nieuw, N bijgewerkt, N verwijderd". **Kopieën wissen** removes all copies Planner made in a destination calendar. If Google asks to sign in again, press **Opnieuw aanzetten**.
- **Windows** (Windows only): **Start bij aanmelden**. Closing the window keeps Planner in the tray next to the clock, with the timer.
- **Back-up**: export or import your settings as a file.

Settings are the same on every device you sign in on with the same Google account.

## 7. Troubleshooting

- **A Notion database is missing:** share it in Notion with the connection "Planner" (Notion page › ••• › Connections).
- **"Aanmelding verlopen" on an account:** the sign-in expired or was revoked; press **Opnieuw verbinden**.
- **Reminders don't show on the website:** allow notifications for planner.wim.to in the browser's site settings.

## Android app (Time Tracker for Notion)

`android/` still holds the Time Tracker for Notion app until Planner for Android is built. Its guide:


This guide assumes the app is installed ([installation.md](installation.md)). Steps are the same on Windows and Android unless noted. On Android, **Settings** is the gear icon at the top-right of the timer screen.

### 1. Prepare Notion

#### 1.1 The Time Entries database

The app needs a database with at least:

| Column | Type | Used for |
|---|---|---|
| **Name** | Title | What you worked on (empty description → today's date) |
| **Time** | Date | Start and end |
| **Status** | Status | One option for running (e.g. *In progress*), one for finished (e.g. *Done*) |

To create one:
1. Make a new page.
2. Type `/database` › **Database - Inline**.
3. Add a **Date** column `Time` and a **Status** column `Status`. A Status column comes with *Not started*, *In progress* and *Done*.

**Optional: link entries to projects.** Add a **Relation** column pointing at your projects or clients database. The app detects it, keeps the link while you edit a running timer, and copies it when you restart an old entry. It never removes a link set in Notion.

#### 1.2 Create a connection and give it access

Only a **Workspace Owner** can create a connection.

1. Go to [app.notion.com/developers](https://app.notion.com/developers) › **Internal connections** › **Create a new connection**.
2. Name it (e.g. `Time Tracker`) and pick the workspace.
3. On **Configuration**, enable **Read content**, **Update content** and **Insert content**.
4. Copy the **Installation access token** (starts with `ntn_` or `secret_`). Treat it like a password.
5. Open the page that contains your database › **•••** › **Connections** › **Add connection** › `Time Tracker` › **Confirm**.

Everything inside that page is included.

### 2. Connect the app

Until you are signed in and a workspace is set, the timer screen shows **Connect to Notion** (or **Add a workspace**) with an **Open settings** button instead of the timer.

#### 2.1 Sign in

**Settings** › **Sign in with Notion**. Your browser opens Notion's page: choose your workspace, tick the pages and databases the app may use (your Time Entries database, the projects database, and a page for settings sync), and click **Allow**. Back in the app you see **Signed in to <workspace>**.

To share more (or fewer) pages later: **Settings** › **Choose pages**. **Sign out** forgets the sign-in on this device.

#### 2.2 Add a workspace

A *workspace* is one Time Entries database plus how you use it. Add several to track in several databases (e.g. work and a side project).

1. **Settings** › **Workspaces** › **+ Add workspace**.
2. Fill in:

| Field | Value |
|---|---|
| **Name** | Shown on the timer and presets, e.g. `Work` |
| **Time Entries database** | Your database. If the list is empty, click **Refresh**; if still empty, the connection lacks access (step 1.2.5). |
| **Date range field** | `Time` |
| **Status field** | `Status` |
| **Running status option** | *In progress* |
| **Completed status option** | *Done* |
| **Extra fields** *(optional)* | Up to five more columns shown on the timer (text, number, select, multi-select, status, date, checkbox, URL, email, phone, people, relation, file URL). Tick **Required** to block stopping until filled. |
| **Description required** | Block stopping until a description is entered |
| **Time rounding** | No rounding, 5, 10 or 15 minutes |
| **Workspace colour** | Colours the timer, preset chips, Windows tray icon and the clock on the Android launcher shortcuts (long-press the app icon) |

3. **Save**, then go back to the timer with the **←** arrow.

To change the order of your workspaces, drag one by its handle (Android) or use its up and down buttons (Windows). To remove one, open it and tap **Remove workspace** at the bottom (Android), or click its bin (Windows); both ask first. Its presets go with it; your time entries stay in Notion.

### 3. Track time

#### Start

1. Choose a **Workspace**: tap or click its name above the timer.
2. Type what you are working on in **Description**. Leave it empty to title the entry with today's date.
3. Forgot to start the timer earlier? Pick a **Start time**. Empty means now; a time later than now counts as yesterday's.
4. Fill in extra fields.
5. Press **Start**.

A Notion row appears with the running status. On Windows the tray stopwatch turns the workspace colour (red without one). On Android a notification shows the running timer.

#### While running

| Action | Effect in Notion |
|---|---|
| Edit the description | Title saved shortly after you stop typing (right away on **Enter** or when you click away) |
| Change an extra field | Saved shortly after you stop typing |
| Change **Start time** | Start corrected, e.g. if you forgot to press Start |
| Fill **End time** | Stops the timer at that time |

#### Stop

Press **Stop**. Unsaved edits are flushed first. The row gets its end time and the *done* status. With rounding, start and end are rounded to the nearest step and the entry lasts at least one step.

Also possible:
- **Windows:** tray icon › right-click › **Stop timer**.
- **Android:** **Stop** in the notification, even with the app closed.

#### Lists on the timer screen

- **Active timers:** entries running in Notion, e.g. started on your phone. Click one to continue it on this device.
- **Recent time entries:** the last finished entries. ▶ starts a new timer with the same details. If they couldn't be loaded (for example offline), the section says so with **Retry**.
- **Refresh:** both lists reload automatically every minute, or on demand with the refresh button (bottom on Windows, top on Android).

If the timer is stopped on another device, this one clears it within a minute: **Timer was stopped on another device.**

### 4. Presets

A preset remembers a workspace, a title, a description and extra field values, and starts a timer in one click.

**Create:** click the pen button after the preset chips (or **New preset** when you have none yet) › **New preset**. The editor starts from what is in the timer form: pick the workspace, enter a name (required, it's the chip label), the description and extra field values › **Save**.

**Edit, reorder, remove:** the pen button after the chips opens **Manage presets**. Each preset has a pen to edit it. To change the order, drag a preset by its handle on Android, or use its up and down buttons on Windows. **Remove preset** is at the bottom of the edit screen.

Required extra fields (marked *) may stay empty in a preset: they only have to be filled in before the timer stops.

**Use:** click a preset chip at the top of the timer screen. If a timer is running, choose **Stop & start new** or **Cancel**. Chips appear once a key is set.

**Without opening the app:**
- **Windows:** right-click the tray icon (first 10 presets), or launch the app with `--preset=<id>` (see [api.md](api.md#4-windows-command-line-arguments)).
- **Android:** long-press the app icon (up to 4 presets).

**Manage:** click the pencil after the chips. Reorder (drag handles on Android, arrows on Windows) or open a preset to edit or remove it, then **Close**.

### 5. Same settings on every device

Settings sync copies these between your devices, through Time Tracker's sign-in server:
- workspaces, extra fields, presets, rounding and colours;
- appearance, language and date/time format.

It does **not** copy your Notion sign-in or device-only options (**Keep window on top**, **Start with Windows**, Android dynamic colour).

Sync is on by default: sign in with the same Notion account in the same workspace on each device, and the settings follow. A new device with no workspaces takes them from the server. To stop it on one device: **Settings** › **Sync** › untick **Sync settings between my devices**. **Delete synced settings** removes the copy on the server and turns sync off on that device.

Changes reach other devices within about a minute. If the same settings changed on two devices, the most recent save wins as a whole.

### 6. Other settings

| Setting | Platform | Effect |
|---|---|---|
| Theme | both | Auto, light or dark |
| Dynamic colour | Android 12+ | Material You colours from the wallpaper |
| Language | both | English, Dutch, French, German, Spanish, Italian, or system |
| Date / time format | both | `DD/MM/YYYY`, `MM/DD/YYYY`, `YYYY-MM-DD`; 24h or 12h |
| Keep window on top | Windows | Mini window stays above others |
| Start with Windows | Windows | Starts hidden in the tray at login |
| Show "Open in Notion" link / archive action | both | Extra actions on active and recent entries (archive moves the page to Notion's Trash) |

### 7. Troubleshooting

| What you see | Fix |
|---|---|
| **Connection failed** on test | Re-copy the token without spaces around it |
| **No databases found** | The connection has no access to the page (step 1.2.5), then **Refresh** |
| **Fill in required fields before stopping.** | Fill the red fields, press **Stop** again |
| **Page not found in Notion** | The entry was deleted. **Close**, or restore it from Notion's **Trash** |
| Window closed but app won't reopen (Windows) | It's in the tray: **^** next to the clock › right-click › **Open** |
| **Windows protected your PC** | **More info** › **Run anyway** (unsigned installer) |
| **App not installed** (Android) | Allow installs from the Files app; uninstall a self-built copy first |
| No notification (Android) | Settings › Apps › Time Tracker › Notifications › on |
| No preset shortcuts (Android) | Create a preset and open the app once, then long-press the icon |
# Privacy policy

_Last updated: 2026-12-14_

Planner (web, Windows and Android) plans your Notion and ClickUp tasks in your Google Calendar and tracks your time in Notion. The apps have no analytics, advertising or crash reporting. Timer notifications on Android go through Google's Firebase Cloud Messaging (see below). The website counts visits with Cloudflare Web Analytics (see below). The same text is on the website: `web/public/privacy.html` (https://planner.wim.to/privacy.html).

## What Planner reads and changes

- **Google Calendar (www.googleapis.com) and Google Contacts (people.googleapis.com).** When you sign in with Google, Planner asks for your name and e-mail address, access to your list of calendars (to show it, and to change a calendar's colour when you change it in Planner), access to the events in your calendars, access to your Google Tasks, and read-only access to your contacts, your "other contacts" (people you e-mailed) and, for a Google Workspace account, your organisation's directory. It shows your events, and creates, moves and deletes the appointments and time slots you plan in it. It also answers invitations (Ja, Nee, Misschien) when you ask it to. When you add guests to an appointment, Planner writes their e-mail addresses (and the names it already saw in your events) into that event in Google Calendar; Google e-mails them an invitation only when you choose to. When you turn on Google Meet, Google makes the link; when you attach a Google Drive file, Planner writes the link and the name you see into the event and never opens the file or changes who may see it. When you give an appointment a project or a colour, Planner writes the colour and the project's internal id into that event (the project id as a private property that only your calendar sees). The suggestions while you type come from the guests of the events Planner already loaded and from your Google contacts, other contacts and Workspace directory (names and e-mail addresses only, read from people.googleapis.com). Planner keeps that list only in memory on the device, never on the server, and never changes your contacts. For Google's birthdays, Planner reads the birthday (only that) of the contact a birthday comes from, to show the age; the year is kept only in memory on the device. To show your profile photo on the account button, Planner reads the main Google account's own name and photo address (people.googleapis.com, `people/me`) and loads the photo from Google's image server (googleusercontent.com, without your sign-in); the name, the address and the photo are kept only on the device until you sign out, never on the server.
- **Notion (api.notion.com).** You choose on Notion's own page which pages and databases Planner may use. Planner reads your tasks and time entries there, and creates and updates them when you plan a task or track time. When you add an extra field for a person to a time database, Planner reads the list of people in your Notion workspace (names) to offer them as choices; it keeps that list only in memory. When you make a meeting note for an event, Planner creates a page in the project's meeting notes database with the event's title, date, link and guest names, and reads the people of your Notion workspace with their e-mail addresses to fill in the guests who are among them; it keeps that list only in memory. The note that is linked to an event is kept on your own copy of the Google event (its Notion page ID and title), where the guests can't see it. When a task source shows only the tasks assigned to you, Planner asks Notion which Notion user the connection belongs to, to compare it with the people on each task; it keeps that only in memory. When you use Routines, your routines and what you did (done, skipped or planned moments with their date and time) are kept in the two Notion databases you choose or let Planner make under a page you pick; Planner reads and writes them there and nowhere else.
- **ClickUp (api.clickup.com).** Planner reads the tasks in the workspaces you allow, and updates their dates, assignees and status when you change them in Planner.
- **Toggl Track (api.track.toggl.com, only if you turn it on for a project).** With the API token you enter, Planner reads your Toggl e-mail address, your workspaces, clients, projects and project tasks (to pick from) and your own time entries in the weeks you look at, and shows them. When you start or stop a Toggl timer, or change or delete a Toggl entry in Planner, it sends that to Toggl.
- **Updates (Windows app only).** A few times a day the installed app asks GitHub (github.com) whether a newer Planner release exists and, if so, downloads it from GitHub's release storage. It sends nothing about you or your data, only what any download sends (such as your IP address), under [GitHub's privacy statement](https://docs.github.com/site-policy/privacy-policies/github-general-privacy-statement).
- **Google Firebase Cloud Messaging (Android, while signed in with Google).** Delivers the timer notifications and the calendar-change messages below. To get a push address, the Android app registers with Firebase, which sees your phone's app installation ID and IP address, under [Google's privacy policy](https://policies.google.com/privacy) and the [Firebase privacy information](https://firebase.google.com/support/privacy). The message itself carries the timer details below. No Firebase analytics or crash reporting is used.
- Nothing is sent anywhere else. Links you open from the app (a Notion page, a ClickUp task, a Toggl entry, a video call) open in your browser.

Planner's use of information received from Google APIs adheres to the Google API Services User Data Policy, including the Limited Use requirements.

## Planner's server (planner.wim.to)

A small Cloudflare Worker run for this app (`worker/`).

- *Signing in:* it receives the one-time sign-in code from Google, Notion or ClickUp (on Android, Google's code can also come from Google Play services, which shows the Google accounts already on the phone; the phone sends nothing else), or the renewal token when a sign-in needs renewing, passes it on together with the app's own secret, and returns the answer to the app. For Google, that answer also carries your e-mail address (`email`), which the server reads from Google's ID token and does not store or log. It does not keep these, except the sign-ins of extra Google accounts, your Notion and ClickUp sign-ins and your Toggl API tokens (see below).
- *Web version:* a web page may not call Notion's, ClickUp's or Toggl's API directly, so the web version sends those calls through the server (`/api/notion/`, `/api/clickup/`, `/api/toggl/`, the last one only for reading, starting and stopping timers, and changing or deleting your Toggl entries), which forwards them with your own sign-in and passes the answer back. It does not keep or log them. The Windows app calls Notion, ClickUp and Toggl directly.
- *Your settings across devices:* the server keeps two small documents per Google account: your Planner settings (projects, colours, which calendars, databases and lists to use, display choices such as the date and time format, notification and calendar sync choices) and your planning (the dates you planned ClickUp and Google Tasks tasks on, and which tasks you added to which meeting, by task and event id). They hold no task contents, events, time entries or sign-in tokens.
- *Your extra Google, Notion, ClickUp and Toggl connections across devices:* so you connect them only once, the server keeps those sign-ins (the tokens Google, Notion and ClickUp gave Planner for each extra account with its e-mail address or workspace name, and each Toggl API token you entered with its Toggl e-mail address) under your main Google account, encrypted, and gives them to the other browsers and devices where you sign in with the same main Google account. You can connect several accounts per service. An extra Google account is only asked for its calendars, tasks and contacts and its e-mail address; its sign-in can't open Planner settings or planning of its own. It renews the extra Google and the Notion sign-ins itself, so their renewal tokens never leave the server. When Notion or Google refuses to renew one of them, the server notes the time of that refusal (nothing else, for at most a day), so it only removes the sign-in when it is still refused some minutes later. **Loskoppelen** (disconnect) of one of these accounts on any device deletes it from the server and so from every device. Your main Google sign-in stays on each device.
- *Calendar sync (only if you turn it on):* to copy events between your calendars on a schedule while no app is open, the server keeps your Google renewal token, encrypted, and uses it only to read your chosen source calendars and write copies into your chosen destination calendar. It keeps the time and the counts of the last run, never the events. Setting **Automatisch synchroniseren** to **Uit** deletes the token.
- *Google Tasks (advanced), only if you connect it:* the Google Tasks API keeps only a task's day, so to read and write the time of your tasks the server uses Google's own sign-in for Android apps, as the Google Tasks app does. You paste a temporary sign-in token from accounts.google.com once; the server exchanges it at Google (android.clients.google.com) for a long-lived Google key and keeps that key, the account's e-mail address and a random device id under your main Google account, encrypted. Each of your Google accounts (the main one and every extra one) can be connected this way on its own, from that account's page in Settings; the server checks the pasted sign-in is that account by the address Google gives for it and, if needed, by the ids of that account's task lists, which the app sends. That key gives access to your whole Google account; the server uses it only to read your Google Tasks lists and tasks from Google's Tasks service (tasks-pa.clients6.google.com), and to write a task's day and time when you change it in Planner, and passes on only ids, titles, days, times and repeat information to your own app, never storing them; your app keeps the last answer in its local cache on your device, like your other tasks. This access is unofficial and not supported by Google. **Loskoppelen** (disconnect) on the account's page in Settings deletes that account's key; you can also revoke it in your Google Account under Security, as an "Android device".
- *Place suggestions for an event's location:* while you type a location (from 3 characters), the app sends the typed text, the app's language, your device's region setting and a random session id to the server, which asks Google Maps (Places API, places.googleapis.com) for matching places with Planner's own key and passes up to 5 names and addresses back. When you pick one, it asks Google for that place's address. The server keeps nothing and sends Google nothing about you or your device location.
- *Opening a place in Google Maps:* the map button beside an event's location (and a tap on the place on the watch) opens that location's text in Google Maps (the Maps app or your browser) only when you tap it. Planner itself sends nothing for it.
- *Timer notifications on the phone:* each Android phone signed in with Google gives the server its push address (a Firebase Cloud Messaging token), which it keeps under your Google account, at most 10 per account. When you start, change, stop or discard a timer on Windows or the website, that device sends the timer (its Notion page ID, project, start time, description and linked task and opdracht IDs) to the server, which passes it on to your phones through Firebase and does not keep it. Signing out of Google on the phone removes its push address.
- *Calendar changes:* so the phone shows a change to your Google calendars at once, the Android app asks Google Calendar to tell Planner's server when a calendar it shows changes (a push channel, renewed weekly). Google's note only names the channel and that something changed, never what; the server passes `calendar changed` on to your phones through Firebase and keeps nothing. The channel carries your Google account ID with a signature, so the server knows whose phones to tell.
- *Task and time changes:* in the same way, the Android app makes a webhook named "Planner" at ClickUp for each ClickUp list, folder, space or workspace your projects read, and at Toggl Track for each Toggl workspace a project uses, with your own ClickUp and Toggl sign-ins. ClickUp and Toggl then send the changed task or time entry to Planner's server, which reads only the address (your Google account ID with a signature) and passes `tasks changed` or `time changed` on to your phones; the content is not kept. When a project stops using a source, its webhook is removed. Notion sends changes in the workspaces Planner's connection can see to the server; Notion's message names the workspace and the changed page, and the server keeps, per Notion workspace, which Google accounts have a Notion sign-in there, so it can tell their phones `tasks changed`. Signing out of Notion takes your account off that list. Notion's one-time setup code is shown on the server for half an hour.
- *AI assistants (only if you connect Planner to one):* when you add Planner as a connector in Claude (claude.ai, the Claude apps or Claude Code, see `docs/mcp.md`), ChatGPT or another assistant you allow on Planner's own consent page, you sign in with your main Google account and Claude can then ask the server, through the address `/mcp`, to read your calendars, events, projects, tasks, routines, running timers and tracked time and to create, change or delete events, answer invitations, tick off and plan tasks, tick off and plan routines and start or stop timers, with your own sign-ins (your Google sign-in and the Notion, ClickUp, Toggl and extra Google sign-ins the server keeps). The server passes the answers to Claude and keeps nothing new for this (a task's planning that Planner keeps itself, and a done status you choose, go into your synced planning and settings documents, as when you do it in the app): Claude gets your Google access and renewal tokens sealed (encrypted) so that only the server can open them. What the assistant does with the answers is under its own privacy policy ([Anthropic's](https://www.anthropic.com/legal/privacy) for Claude, [OpenAI's](https://openai.com/policies/privacy-policy) for ChatGPT). The same applies to ChatGPT wherever this paragraph says Claude. Removing the connector in Claude, or Planner's access in your Google Account, ends it.
- *Visit counts (website only):* the website at planner.wim.to uses Cloudflare Web Analytics, which counts page views and load times without cookies and without following you across sites. It sees no tasks, events or sign-ins. The Windows and Android apps don't use it.
- Cloudflare, which runs it, sees the requests like any web host does (for example your IP address), under [Cloudflare's privacy policy](https://www.cloudflare.com/privacypolicy/).

## What Planner stores on your device

- **Your sign-ins** (the tokens Google, Notion and ClickUp gave the app, and your Toggl API tokens; for extra Google accounts, Notion and ClickUp only the current access token, the server keeps the rest).
  - Windows: encrypted with Windows' own data protection (Electron `safeStorage`), in `%APPDATA%\Planner` (the Dev test build in `%APPDATA%\Planner Dev`).
  - Web: in the browser's local storage for planner.wim.to.
  - **Loskoppelen** (disconnect) in Settings deletes a sign-in; for extra Google accounts, Notion, ClickUp and Toggl also on the server and every other device. You can also revoke access at any time: Google in your Google Account, Notion under Settings > Connections, ClickUp under Settings > Apps, Toggl by resetting your API token in Toggl's profile settings.
- **Your settings and a copy of what was last loaded**, so the app opens quickly and works offline: in the same place. This includes the project you last started a timer for, your recent time entries and which running timer you chose to continue here, which stay on this device.
- **Changes made without a connection**, until they are sent to Google, Notion or ClickUp (then they are removed): in the same place, on this device only.
- **Signing out of your main Google account** on a device removes that account's copy of the two synced documents, the copy of what was last loaded, the changes that still waited to be sent from that device and the device's own choices that name that account's projects (such as the project you last started a timer for). The documents on the server stay, for your other devices and your next sign-in.
- **Deleting your data from Planner's server** (Settings › Accounts › your main Google account › **Delete your data from Planner’s server**, in every app): the server deletes everything it keeps for your account (both documents, the extra Google, Notion, ClickUp and Toggl sign-ins, the calendar sync token, the Google Tasks (advanced) keys, your phones' push addresses and your account's place in the Notion workspace lists), asks Google to end Planner's access to your account, and signs this device out. Cloudflare may take up to a minute to remove the last copies everywhere. Another device keeps its own copy until you sign out there. It can't put it back on the server, unless you sign in to Planner there again. Your calendars, tasks and time entries stay in Google, Notion, ClickUp and Toggl.
- **Reminders** (Meldingen) are worked out and shown on your own device. They send nothing.
- **Calendar files and links you open with Planner** (an .ics file, a Google Calendar or Outlook "add to calendar" link, or one dropped on or pasted into the app) are read on your device only to fill in the new appointment; Planner keeps nothing of them. Only the appointments you then save go to Google Calendar. A webcal:// link opens Google Calendar's own subscribe page in your browser; Planner itself does not fetch the feed.

The Windows uninstaller keeps your settings folder, so a reinstall picks up where you left off; delete the folder above to remove them.

## Android

The Android app calls the same services as above (Google Calendar, Notion, ClickUp, Toggl Track if
you turn it on, and Planner's server for signing in, your Notion, ClickUp and Toggl connections, the two synced documents and the push
address for timer notifications) and Firebase Cloud Messaging, and nothing else. It does not use the server's
pass-through.

- **Stored on the phone:** your sign-ins, encrypted with the Android Keystore
  (`EncryptedSharedPreferences`); your settings; a copy of what was last loaded, so the app opens
  offline; changes made without a connection, until they are sent; the view and date you last used; the project you last started a timer for; which reminders are scheduled; and, while signed in
  with Google, the push address the server has for the phone. Your sign-ins, the copy, the waiting changes, the push
  address and the reminders are never included in Android's backup or phone-to-phone transfer. Your
  settings can be, if you turned Android's backup on (with a fingerprint of your account address, not the
  address itself, so they never end up in another account). Uninstalling the app deletes everything.
  Signing out of your main Google account removes the synced documents' copy, the copy of what
  was last loaded and the waiting changes from the phone, as on the other devices.
- **Reminders and widgets** are worked out on the phone from that copy. Every 15 minutes, when there
  is a network, the app loads the coming two weeks in the background to keep them up to date, and
  again within moments when one of your Google calendars changes (see *Calendar changes* above).
- **Calendars on this phone** (off unless you turn it on in Settings): Planner then reads the
  calendars stored on your phone, such as a local calendar or another account's, to show them
  next to your Google calendars. It only reads them, never changes them, and sends nothing from
  them anywhere: they stay on the phone, apart from the copy of what was last loaded.
- **Health Connect** (only when you link a routine to it): Planner reads, on the phone only, the
  workouts (type, start and end), steps, water, mindfulness sessions or sleep (start and end) that
  apps such as your watch or a fitness app saved in Health Connect, for yesterday and today, and only
  the kind a linked routine needs. It never writes to Health Connect. When one counts, Planner ticks
  the routine off in your own Notion log, with what counted ("Hardlopen, 32 min") and Health
  Connect's ids of those records, so they count once. The phone also keeps which records counted
  for 7 days. Nothing else from Health Connect leaves the phone, and it is never sent to Planner's
  server, Google or anyone else. **Verbinding verbreken** in Instellingen › Routines › Health
  Connect, or Health Connect's own settings, takes the permissions back.
- **A timer from the PC or the website** arrives as a push message and only changes the timer
  notification and the widgets on the phone; nothing is written to Notion for it.
- **Sharing to Planner:** text you share from another app is only used to fill in the new task (a calendar link or file the new appointment).

Permissions:

- **Internet:** to talk to the services above.
- **Receive push messages** (`com.google.android.c2dm.permission.RECEIVE`), **network state** and
  **wake lock**: added by Firebase Cloud Messaging, to receive timer notifications from the PC and
  the website. Network state and wake lock are also used by the widgets' background updates.
- **Notifications:** reminders and the running timer. You can refuse it; the app works without.
- **Live Updates** (`POST_PROMOTED_NOTIFICATIONS`, Android 16 and later, no prompt): the running timer's notification shows at the top of the lock screen and as a chip with the elapsed time in the status bar. You can turn it off for Planner in Android's settings. Nothing runs in the background for it: Android counts the time.
- **Alarms and reminders** (`USE_EXACT_ALARM`, granted at install on Android 13 and later; `SCHEDULE_EXACT_ALARM` on Android 12): so reminders come on the minute.
- **Run at startup** (`RECEIVE_BOOT_COMPLETED`): to schedule the reminders and the background refresh again after the phone restarts.
- **Calendar** (`READ_CALENDAR`, read only): asked only when you turn on "Calendars on this phone". You can refuse it; Planner then shows only your Google calendars.
- **Health Connect, read only** (`android.permission.health.READ_EXERCISE`, `READ_STEPS`, `READ_HYDRATION`, `READ_MINDFULNESS`, `READ_SLEEP`, `READ_HEALTH_DATA_IN_BACKGROUND` and `READ_HEALTH_DATA_HISTORY`): asked only for the kind a routine is linked to, when you link it (see *Health Connect* above). Reading in the background lets routines tick off without opening Planner. Reading the history lets *Get history* tick off what you logged up to 120 days back, once when you link a routine or when you tap it; without it Planner reads the last 30 days. What it ticks off goes to your Notion routines log like any tick. You can refuse any of them.

## Wear OS watch (optional)

The watch app only works next to Planner on your phone. It never goes online itself and has no
sign-in.

- **Between phone and watch:** the phone sends the watch what it shows (the coming week of
  your calendar, with each event's calendar, project, description, guests and your answer, the tasks in Taken, the running timer and today's time entries) over Wear OS's own
  connection between paired devices (Google Play services' Data Layer). Each reminder the phone
  shows goes to the watch the same way (its title and time), so the watch shows it itself, and so do the coming four days' reminders, so the watch can show them at their time while the phone is out of reach; the watch tells the phone which ones it will show. A tap on the watch
  (start or stop a timer, tick off a task, answer an invitation, a new appointment or task with what you said or typed
  for its title) goes back to the phone the same way, and the phone does the change at the service.
  For a new appointment or task the phone also sends the names of the calendars and task lists it
  can go in. The watch's Filter (the calendars and projects it leaves out, as their ids) goes to
  the phone the same way, and the phone sends their names and colours for that list. Nothing goes through Planner's server or any other server for this.
- **Stored on the watch:** a copy of what the phone last sent (also the coming reminders), so the watch shows it at once, and
  the calendar and task list you chose last for something new. It is
  never backed up or transferred, and uninstalling the watch app deletes it.
- **Permission on the watch:** **Notifications**, to show the running timer on the watch face and
  Planner's reminders. You can refuse it; the app, tiles and complications work without.
  **Live Updates** (`POST_PROMOTED_NOTIFICATIONS`, Wear OS 7, no prompt): the running timer with
  its time in a status chip.
  **Alarms and reminders** (`USE_EXACT_ALARM`, granted at install): so the reminders the watch
  shows on its own come on the minute, also while the phone is out of reach. **Run at startup**
  (`RECEIVE_BOOT_COMPLETED`): to set those alarms again after the watch restarts.

If this changes, this file will be updated **before** the change is released.

Questions: open an issue at https://github.com/wim-to/planner/issues.

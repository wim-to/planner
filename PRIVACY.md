# Privacy policy

_Last updated: 2026-11-28_

Planner (web, Windows and Android) plans your Notion and ClickUp tasks in your Google Calendar and tracks your time in Notion. It has no analytics, advertising or crash reporting. The same text is on the website: `web/public/privacy.html` (https://planner.wim.to/privacy.html).

## What Planner reads and changes

- **Google Calendar (www.googleapis.com).** When you sign in with Google, Planner asks for your name and e-mail address, read access to your list of calendars, and access to the events in your calendars. It shows your events, and creates, moves and deletes the appointments and time slots you plan in it. It also answers invitations (Ja, Nee, Misschien) when you ask it to.
- **Notion (api.notion.com).** You choose on Notion's own page which pages and databases Planner may use. Planner reads your tasks and time entries there, and creates and updates them when you plan a task or track time.
- **ClickUp (api.clickup.com).** Planner reads the tasks in the workspaces you allow, and updates their dates, assignees and status when you change them in Planner.
- **Updates (Windows app only).** A few times a day the installed app asks GitHub (github.com) whether a newer Planner release exists and, if so, downloads it from GitHub's release storage. It sends nothing about you or your data, only what any download sends (such as your IP address), under [GitHub's privacy statement](https://docs.github.com/site-policy/privacy-policies/github-general-privacy-statement).
- Nothing is sent anywhere else. Links you open from the app (a Notion page, a ClickUp task, a video call) open in your browser.

Planner's use of information received from Google APIs adheres to the Google API Services User Data Policy, including the Limited Use requirements.

## Planner's server (planner.wim.to)

A small Cloudflare Worker run for this app (`worker/`).

- *Signing in:* it receives the one-time sign-in code from Google, Notion or ClickUp, or the renewal token when a sign-in needs renewing, passes it on together with the app's own secret, and returns the answer to the app. It does not keep these.
- *Web version:* a web page may not call Notion's or ClickUp's API directly, so the web version sends those calls through the server (`/api/notion/`, `/api/clickup/`), which forwards them with your own sign-in and passes the answer back. It does not keep or log them. The Windows app calls Notion and ClickUp directly.
- *Your settings across devices:* the server keeps two small documents per Google account: your Planner settings (projects, colours, which calendars, databases and lists to use, notification and calendar sync choices) and your planning (the dates you planned ClickUp tasks on, and which tasks you added to which meeting, by task and event id). They hold no task contents, events, time entries or sign-in tokens.
- *Calendar sync (only if you turn it on):* to copy events between your calendars on a schedule while no app is open, the server keeps your Google renewal token, encrypted, and uses it only to read your chosen source calendars and write copies into your chosen destination calendar. It keeps the time and the counts of the last run, never the events. Setting **Automatisch synchroniseren** to **Uit** deletes the token.
- Cloudflare, which runs it, sees the requests like any web host does (for example your IP address), under [Cloudflare's privacy policy](https://www.cloudflare.com/privacypolicy/).

## What Planner stores on your device

- **Your sign-ins** (the tokens Google, Notion and ClickUp gave the app).
  - Windows: encrypted with Windows' own data protection (Electron `safeStorage`), in `%APPDATA%\Planner` (the Dev test build in `%APPDATA%\Planner Dev`).
  - Web: in the browser's local storage for planner.wim.to.
  - **Loskoppelen** (disconnect) in Settings deletes a sign-in. You can also revoke access at any time: Google in your Google Account, Notion under Settings > Connections, ClickUp under Settings > Apps.
- **Your settings and a copy of what was last loaded**, so the app opens quickly: in the same place.
- **Reminders** (Meldingen) are worked out and shown on your own device. They send nothing.

The Windows uninstaller keeps your settings folder, so a reinstall picks up where you left off; delete the folder above to remove them.

## Android

Planner for Android is not released yet. This policy will list what it sends, stores and which permissions it asks for before it is.

If this changes, this file will be updated **before** the change is released.

Questions: open an issue at https://github.com/wimvdon/planner/issues.

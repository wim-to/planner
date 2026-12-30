# Planner in Claude (MCP server)

Planner's server is also an MCP server, so Claude can read and plan your agenda, tasks and timers.
It works in claude.ai, the Claude desktop and mobile apps, Cowork and Claude Code. It uses the same
data as the apps: your Google calendars, the task sources and time databases of your projects in
Planner's settings, and the Notion, ClickUp and extra Google accounts you connected in Planner.

Address: `https://planner.wim.to/mcp`

## Connect it

Planner shows these steps too, with a copy button for the address: Settings → AI assistants (PC,
website and phone).

**claude.ai, Claude desktop and mobile:** Settings → Connectors → Add custom connector. Name
`Planner`, URL `https://planner.wim.to/mcp`, leave the OAuth client ID and secret empty, then
Connect. Google's sign-in opens: choose your **main** Google account (the one you sign in to
Planner with) and allow access. The connector then works on every device where you use Claude.

**Claude Code:**

```
claude mcp add --transport http planner https://planner.wim.to/mcp
```

Then run `/mcp` in Claude Code and choose Authenticate.

**ChatGPT, Meta's Muse and other assistants with MCP connectors:** add a custom connector (in ChatGPT: Settings → Apps & Connectors, developer mode) with the same address and OAuth sign-in. Any https return address can register, so before Google's sign-in Planner shows which app asks and the address the sign-in goes back to, with Toestaan (Allow) and Weigeren (Deny). Only allow an app you just added yourself.

To disconnect, remove the connector in Claude. To end every Claude sign-in at once, remove
Planner's access in your Google Account (https://myaccount.google.com/permissions); the apps then
ask you to sign in again too.

## What Claude can do

| Tool | What it does |
| --- | --- |
| `list_calendars` | Your calendars (main and extra Google accounts), which Planner shows, which can be changed and which projects keep their time slots in each |
| `list_events` | Events in a period (at most two months), from the calendars Planner shows or the ones named. Each says what it is for Planner (`kind`: time slot with its project and tasks, planned routine, meeting, out of office, focus time, working location or event, the same rule as the apps, `docs/planner-spec.md` section 4), your answer to an invitation and its own reminders. `problems` says when a calendar couldn't be read or has more events than could be read; when none could be read the tool answers with an error |
| `create_event` | A new event; a day without a time makes an all-day event; optionally its own reminders |
| `update_event` | Changes the title, times, description, location or reminders; a moved event keeps its length (also in days); e-mail reminders stay as Google has them. `append_description` adds to the description; a description that `list_events` cut off is only replaced with `replace_description`, and a time slot's is never changed. The answer says when guests were not notified. A whole repeating series is refused, only one occurrence can be changed |
| `delete_event` | Deletes an event (Claude is told to ask first); a whole repeating series is refused |
| `respond_to_invite` | Yes, no or maybe on an invitation, as in Planner: only your own answer changes and Google tells the organizer |
| `list_projects` | Planner's projects, their task sources, their time slot calendar and busy/free, and how they track time |
| `list_tasks` | Open tasks (or also recent completed ones) of every project or one project, from Notion, ClickUp and Google Tasks, with status, planning and deadline. Completed ones in Notion: those changed in the last 90 days. `problems` says when a source has more tasks than could be read |
| `complete_task` | Ticks a task off as Voltooien does: Google Tasks completed, ClickUp the list's done (else closed) status, Notion the source's "Status bij voltooien" or the only status of its Complete group. With several and none chosen it never guesses: Claude asks you, passes `status`, and Planner keeps it as the source's choice (synced, as when you answer in the app) |
| `plan_task` | Plans a task on a day (whole day, optionally to a last day) or at a time, or takes it off the calendar, as dragging it in Planner does: written to the Notion planning field, ClickUp's or Google Tasks' date when that is the planning, else Planner's own planning document; refused for a source whose Planning is Geen. Google Tasks keeps only the day. A task linked to a meeting leaves it; a task in a time slot stays in it while its new time lies inside the slot |
| `get_running_timers` | The timers running in the projects' Notion time databases and in Toggl Track. `problems` says when one couldn't be read |
| `start_timer` | Starts a timer in a project, optionally linked to a Notion task; the running timer stops first, as when you switch timers in Planner (unless `keep_running`). A task whose timer runs already keeps it: the tool answers so and changes nothing. A Toggl project starts a Toggl timer with the project's Toggl project and its billable default, as the apps do |
| `stop_timer` | Stops the running timer, Notion rounded as the project rounds (and invoiced at once when the project says so), optionally with a description and an end time; a Toggl timer is stopped in Toggl |
| `list_time_entries` | The time tracked in a period (Notion and Toggl), with each project's total, its weekly goal and, for Notion, whether an entry is invoiced. `problems` says what couldn't be read |
| `list_routines` | The routines (medication, habits) of every project's routine databases, each with its project, today's moments and states, progress of "X keer per …", planned in the current period, streak, 30-day rate and supply. `problems` says when a database couldn't be read; the others are still answered (also with `mark_routine` and `routine_history`) |
| `mark_routine` | Gedaan, Overslaan or open again (undo) on today's next moment, or +1/−1 for a counted routine (`amount` for several at once); uses up or gives back supply as the apps do. What Health Connect ticked off or counted can't be skipped or taken back |
| `plan_routine` | Plans a routine on a day and time as an event in its project's Projecttijd calendar (else its category's), or takes it out again |
| `restock_routine` | Adds one pack (Aangevuld) or a specific amount to a routine's stock |
| `routine_history` | A routine's log of the last days with its streak and rate; each tick-off with `checked_off_at` (when its log page was made) |

When a service broke off its answer to a change, the tool says the change may or may not have been made, so
Claude looks first instead of doing it twice.

Times without an offset are in your own time zone (that of your main Google calendar). A timer
started or stopped from Claude shows on your phone like one from the PC (timer notification).

Not (yet): creating tasks or changing their title or deadline, putting a task into a time slot,
Google Tasks times (a time on a Google task) and editing time entries. Notifications, snoozing and
the per-device notification settings belong to each device and have no tool.

## How it works

- `worker/src/mcp.js`: the MCP endpoint (Streamable HTTP, JSON answers, no sessions; the 2025
  protocol versions and 2026-07-28).
- `worker/src/mcptools.js`: the tools; ticking off and planning tasks are in `mcptasks.js` (a plan
  Planner keeps itself, a removed meeting link and a chosen done status are saved in the synced
  documents through the account's writer, as a device saves them), the time entries and Toggl
  timers in `mcptime.js`, the routine tools in `mcproutines.js`, which reads every
  project's routine databases (`projects[].routineSources`, else the one shared pair) through
  `routinesources.js`, the phone's `RoutineSources` rules. They follow `docs/planner-spec.md` (task sources, the time
  database, rounding) and the Windows app's `lib/`.
- `worker/src/mcpauth.js`: the sign-in. The worker is the OAuth server Claude registers with
  (Dynamic Client Registration) and signs you in with Google's main sign-in, through the redirect
  address Google already knows (`/auth/google/callback`), so nothing changes in Google Cloud. Any
  https redirect address and a local client's `http://localhost` / `http://127.0.0.1` on any port
  can register. Because any website could, `/mcp/authorize` first shows a consent page with the
  app's name and the host the sign-in returns to; Allow posts a sealed copy of the checked request
  back, bound to that browser by a short-lived cookie (`mcp_consent`, HttpOnly, SameSite=Strict), and
  only then goes to Google. Google's way back is bound to the same browser by a second cookie
  (`mcp_google`, HttpOnly, SameSite=Lax, path `/auth/google/callback`): a Google sign-in link passed
  on to someone else ends on an "expired" page and sends nothing to the app. A bad request shows a
  page instead of an error redirect, so a registered address is never reached before Allow or Deny.
  Deny returns `access_denied` to the app. PKCE (S256) is required.
- Nothing is stored for it. The client id, the code and the tokens are sealed with `STATE_SECRET`
  (AES-GCM, label `planner-mcp:`): Claude holds opaque text with your Google access and renewal
  tokens inside, which only this worker can open. The access token lasts as long as the Google
  token in it (about an hour); Claude renews it with the refresh token, and gets a new one each time.
- A tool call makes at most 45 calls to Google, Notion, ClickUp and Toggl (Workers Free allows 50 per
  request); a bigger question gets an answer that asks for fewer calendars or one project.

## Test it

1. After the worker is deployed, open `https://planner.wim.to/.well-known/oauth-protected-resource`:
   it shows `"resource": "https://planner.wim.to/mcp"`.
2. Add the connector in claude.ai as above and sign in with your main Google account.
3. Ask Claude: "What's on my calendar tomorrow?", "Which tasks of <project> are open?", "Start a
   timer for <project>", "Stop my timer".

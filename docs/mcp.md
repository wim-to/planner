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

**ChatGPT (and other assistants with MCP connectors):** add a custom connector (in ChatGPT: Settings → Apps & Connectors, developer mode) with the same address and OAuth sign-in. The server accepts ChatGPT's return addresses (`https://chatgpt.com/connector_platform_oauth_redirect` and `https://chatgpt.com/connector/oauth/<id>`); other web assistants need their return address added to `HOSTED_REDIRECTS` in `worker/src/mcpauth.js`.

To disconnect, remove the connector in Claude. To end every Claude sign-in at once, remove
Planner's access in your Google Account (https://myaccount.google.com/permissions); the apps then
ask you to sign in again too.

## What Claude can do

| Tool | What it does |
| --- | --- |
| `list_calendars` | Your calendars (main and extra Google accounts), which Planner shows, which can be changed and which projects keep their time slots in each |
| `list_events` | Events in a period (at most two months), from the calendars Planner shows or the ones named |
| `create_event` | A new event; a day without a time makes an all-day event |
| `update_event` | Changes the title, times, description or location; a moved event keeps its length |
| `delete_event` | Deletes an event (Claude is told to ask first) |
| `list_projects` | Planner's projects, their task sources, their time slot calendar and busy/free, and how they track time |
| `list_tasks` | Open tasks (or also recent completed ones) of every project or one project, from Notion, ClickUp and Google Tasks, with status, planning and deadline |
| `get_running_timers` | The timers running in the projects' Notion time databases |
| `start_timer` | Starts a timer in a project, optionally linked to a Notion task; the running timer stops first, as when you switch timers in Planner (unless `keep_running`) |
| `stop_timer` | Stops the running timer, rounded as the project rounds, optionally with a description and an end time |
| `list_routines` | The routines (medication, habits) of every project's routine databases, each with its project, today's moments and states, progress of "X keer per …", planned in the current period, streak, 30-day rate and supply |
| `mark_routine` | Gedaan, Overslaan or open again (undo) on today's next moment, or +1/−1 for a counted routine; uses up or gives back supply as the apps do |
| `plan_routine` | Plans a routine on a day and time as an event in its project's Projecttijd calendar (else its category's), or takes it out again |
| `restock_routine` | Adds one pack (Aangevuld) or a specific amount to a routine's stock |
| `routine_history` | A routine's log of the last days with its streak and rate, and when each moment was ticked off (`checked_off_at`, when the log has the Afgevinkt column) |

Times without an offset are in your own time zone (that of your main Google calendar). A timer
started or stopped from Claude shows on your phone like one from the PC (timer notification).

Not yet: Toggl timers, creating or changing tasks, planning a task into a time slot and Google Tasks
times. They can be added as tools later.

## How it works

- `worker/src/mcp.js`: the MCP endpoint (Streamable HTTP, JSON answers, no sessions; the 2025
  protocol versions and 2026-07-28).
- `worker/src/mcptools.js`: the tools; the routine tools are in `mcproutines.js`, which reads every
  project's routine databases (`projects[].routineSources`, else the one shared pair) through
  `routinesources.js`, the phone's `RoutineSources` rules. They follow `docs/planner-spec.md` (task sources, the time
  database, rounding) and the Windows app's `lib/`.
- `worker/src/mcpauth.js`: the sign-in. The worker is the OAuth server Claude registers with
  (Dynamic Client Registration) and signs you in with Google's main sign-in, through the redirect
  address Google already knows (`/auth/google/callback`), so nothing changes in Google Cloud. Only
  Claude's own redirect addresses (`https://claude.ai/api/mcp/auth_callback`,
  `https://claude.com/api/mcp/auth_callback` and Claude Code's `http://localhost` /
  `http://127.0.0.1` on any port) are accepted, so the sign-in can't hand your Planner to another
  website. PKCE (S256) is required.
- Nothing is stored for it. The client id, the code and the tokens are sealed with `STATE_SECRET`
  (AES-GCM, label `planner-mcp:`): Claude holds opaque text with your Google access and renewal
  tokens inside, which only this worker can open. The access token lasts as long as the Google
  token in it (about an hour); Claude renews it with the refresh token, and gets a new one each time.
- A tool call makes at most 45 calls to Google, Notion and ClickUp (Workers Free allows 50 per
  request); a bigger question gets an answer that asks for fewer calendars or one project.

## Test it

1. After the worker is deployed, open `https://planner.wim.to/.well-known/oauth-protected-resource`:
   it shows `"resource": "https://planner.wim.to/mcp"`.
2. Add the connector in claude.ai as above and sign in with your main Google account.
3. Ask Claude: "What's on my calendar tomorrow?", "Which tasks of <project> are open?", "Start a
   timer for <project>", "Stop my timer".

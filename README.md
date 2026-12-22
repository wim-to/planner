# Planner

## Documentation
| | |
|---|---|
| [Architecture](docs/architecture.md) | System design, components and flow |
| [Structure](docs/structure.md) | Project organization and responsibilities |
| [Installation](docs/installation.md) | Requirements and steps to run the project |
| [Technical decisions](docs/decisions.md) | Trade-offs and design justifications |
| [Usage guide](docs/usage.md) | Setting up and using Planner |
| [Specification](docs/planner-spec.md) | What Planner does on every platform, and where its data lives |
| [API](docs/api.md) | Synced settings format, IPC bridge, server endpoints |
| [Testing](docs/testing.md) | How to run tests and what they cover |
| [Planner in Claude](docs/mcp.md) | Connecting Planner to Claude (MCP server) and what Claude can do |

---

## Description

Planner puts your Notion and ClickUp tasks next to your Google Calendar, so you can plan them into your week and track the time you spend on them in Notion.

- **What it does:**
  - Shows your Google calendars by day, three days, week or month, with your open tasks beside them, grouped by deadline.
  - Plans a task by dragging it into the calendar (the date is written back to Notion or ClickUp), or bundles tasks of one project into a time slot in a separate "Planner" calendar.
  - Links tasks to a meeting, answers invitations, and opens the video call.
  - Starts and stops timers in a Notion time-tracking database (the same rules as Time Tracker for Notion).
  - Reminders for appointments, planned tasks and deadlines; copies events between calendars on a schedule (calendar sync).
- **What problem it solves:** tasks live in Notion and ClickUp, time lives in the calendar. Planner shows both in one place and writes every change back to where it belongs, so nothing is copied by hand.
- **Real use case:** a freelancer keeps client tasks in Notion and bookkeeping in ClickUp. On Monday they drag the week's tasks into their calendar, start a timer when a time slot begins, and see on Friday what is left.

## Quick start

- **Web:** open https://planner.wim.to and sign in with Google. The first-run setup asks for your calendars, a calendar for time slots, and Notion or ClickUp.
- **Windows:** download the installer (`.exe`) from the [latest release](https://github.com/wim-to/planner/releases/latest).

Full walkthrough: [docs/usage.md](docs/usage.md).

To run it from source:

```bash
git clone https://github.com/wim-to/planner.git
cd planner/windows
npm install
npm run dev        # Windows app (Electron)
npm run build:web  # the website, into web/dist
```

## Technologies used

| Area | Windows app and website (`windows/`) | Server (`worker/`) |
|---|---|---|
| Language | JavaScript (ES modules, CommonJS in Electron main) | JavaScript (ES modules) |
| UI | React 19, Fluent UI icons, own CSS (Fluent 2 look) | |
| State | Zustand | Durable Objects, Workers KV |
| Shell / runtime | Electron 44 (tray, start with Windows, single instance) or the browser | Cloudflare Workers (also serves `web/dist`) |
| Build | Vite 6 (one UI, two modes: Electron and `--mode web`), electron-builder (NSIS), Node.js 24 | Wrangler |
| Tests | `node:test`, ESLint, installer smoke test on Windows | `node:test` |

- **External services:** Google Calendar API, Notion API, ClickUp API.
- **Android:** Kotlin, Jetpack Compose and Material 3 (`android/`), with home-screen widgets (Glance). See [android.md](docs/android.md).
- **CI/CD:** GitHub Actions checks every pull request (with a Dev installer to try) and publishes one release.
- **Rules for Claude Code sessions:** [`CLAUDE.md`](CLAUDE.md). **Privacy:** [`PRIVACY.md`](PRIVACY.md).
- **Licence:** Source available for reference; all rights reserved. See [LICENSE](LICENSE).

## Architecture (summary)

One React UI runs in two places: inside the Electron app on Windows, and as the website at planner.wim.to. It talks to Google Calendar, Notion and ClickUp with the user's own sign-ins; the external service is always the source of truth. The server (`worker/`) holds the app secrets for signing in, keeps the synced settings and planning per Google account, forwards the website's Notion and ClickUp calls, and runs calendar sync on a schedule.

On Windows the sign-ins and all HTTP calls stay in the Electron main process; the React UI reaches them only through a narrow preload bridge (`window.plannerAPI`). Details: [docs/architecture.md](docs/architecture.md).

## Project structure

```
planner/
├── .github/            CI, release, PR template, Dependabot
├── CLAUDE.md, PRIVACY.md
├── windows/            Electron app and the shared React UI
│   ├── electron/       Main process, preload bridge, sign-in, tray
│   ├── src/            React UI, Zustand store, plain modules + tests, locales (nl-BE, en-GB, fr, de, es, it)
│   ├── assets/         App icons (d-kalender-taart)
│   └── scripts/        Installer smoke test
├── web/                Static files for the website; the build lands in web/dist
├── worker/             Cloudflare Worker: sign-in, sync, proxy, calendar sync, website
└── android/            The Android app (Kotlin, Compose)
```

Full tree: [docs/structure.md](docs/structure.md).
